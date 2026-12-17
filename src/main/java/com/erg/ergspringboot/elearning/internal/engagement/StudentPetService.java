package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetHatchStatsResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetLeftResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Hunger;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Row;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.State;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The student PET (V215, V219): appends the rank facts to its ledger with {@link PetEngine}, and the student's own reads and actions. */
@Service
public class StudentPetService {

    static final int RECENT = 10;
    static final int NAME_MAX = 20;
    static final int STREAK_STRIP_DAYS = 7;

    private static final String ROW = "from student_pet where tenant_id = :t and student_id = :s";
    private static final Random DRAW = new SecureRandom();

    /** The first hand-in (assignment, redo or self-study) of each Vietnam day in [from, to): the egg's DAY events (BUG-096). */
    private static final String HAND_IN_DAYS = """
            select min(a.submitted_at) as at from lms_attempts a
            where a.tenant_id = :tenantId and a.student_id = :studentId
              and a.submitted_at >= greatest(cast(:from as timestamptz), cast(:rankStart as timestamptz))
              and a.submitted_at < cast(:to as timestamptz)
              and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
            group by cast(a.submitted_at at time zone 'Asia/Ho_Chi_Minh' as date)
            """;

    /**
     * Local days in [from, to] on which the student had open work: an assignment of theirs with a due date, open by the day's end,
     * not due before the day, and not handed in by the day's end. Same recipients rule as {@link StudentRankService#FACTS}.
     * With :dueOnly only the day the work falls due counts (owner 17/12/2026: the streak breaks on a missed due day, not on
     * days before it); the PET's hunger still counts every open day.
     */
    private static final String OPEN_DAYS = """
            select distinct cast(d.day as date)
            from generate_series(cast(:from as timestamp), cast(:to as timestamp), interval '1 day') as d(day)
            join lms_assignments asg on asg.tenant_id = :t and asg.due_at is not null
                 and lower(asg.status) in ('assigned', 'active', 'published')
                 and asg.due_at >= cast(:from as timestamp) at time zone :zone
                 and asg.due_at >= d.day at time zone :zone
                 and (not cast(:dueOnly as boolean) or asg.due_at < (d.day + interval '1 day') at time zone :zone)
                 and coalesce(asg.start_at, asg.created_at) < (d.day + interval '1 day') at time zone :zone
            where (exists (select 1 from assignment_recipients r where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id and r.student_id = :s)
                   or lower(coalesce(asg.recipient_mode, 'class')) = 'class'
                      and not exists (select 1 from assignment_recipients r where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id)
                      and exists (select 1 from lms_students st where st.tenant_id = asg.tenant_id and st.id = :s
                                    and st.academic_class_id = asg.academic_class_id))
              and not exists (select 1 from lms_attempts a
                              where a.tenant_id = asg.tenant_id and a.assignment_id = asg.id and a.student_id = :s
                                and a.submitted_at < (d.day + interval '1 day') at time zone :zone
                                and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0)
            """;

    private final LmsStudentIdentityLookup identities;
    private final NamedParameterJdbcTemplate jdbc;
    private final RankSeasons seasons;

    public StudentPetService(LmsStudentIdentityLookup identities, JdbcTemplate jdbc) {
        this.identities = identities;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.seasons = new RankSeasons(jdbc);
    }

    private record Stored(State state, LocalDate hungerDay, int hungryDays, String species, String name) { }

    /**
     * Appends the facts of {@code season} not in the ledger yet (a MISSED after a written SUBMIT is skipped, like the rank), then
     * settles the hunger of the ended days; serialized per student by the row lock. Runs inside the rank recompute and before each read.
     * shortcut: only the given season is read, so a fact left unwritten at a season roll-over is dropped; widen the window if it matters.
     */
    @Transactional
    public void append(String tenantId, String studentId, Season season) {
        MapSqlParameterSource key = key(tenantId, studentId);
        jdbc.update("insert into student_pet (tenant_id, student_id) values (:t, :s) on conflict do nothing", key);
        Stored stored = jdbc.query("select * " + ROW + " for update", key, rs -> {
            rs.next();
            return new Stored(new State(rs.getInt("warmth"), instant(rs, "hatched_at"), rs.getInt("growth"), rs.getInt("seeds"),
                    rs.getBoolean("sad"), rs.getInt("fullness"), rs.getInt("streak"), rs.getObject("streak_day", LocalDate.class)),
                    rs.getObject("hunger_day", LocalDate.class), rs.getInt("hungry_days"), rs.getString("species"), rs.getString("name"));
        });
        State start = stored.state();
        Set<String> written = new HashSet<>(jdbc.query("select assignment_id || '|' || kind from student_pet_ledger "
                + "where tenant_id = :t and student_id = :s and assignment_id is not null", key, (rs, n) -> rs.getString(1)));
        MapSqlParameterSource facts = StudentRankService.factParams(tenantId, studentId, season.start().toOffsetDateTime(),
                season.end().toOffsetDateTime());
        List<Event> events = new ArrayList<>(jdbc.query(StudentRankService.FACTS, facts, (rs, n) -> event(rs)).stream()
                .filter(e -> !written.contains(e.assignmentId() + "|" + e.kind()) && !written.contains(e.assignmentId() + "|SUBMIT"))
                .toList());
        if (!start.hatched()) {
            Set<LocalDate> writtenDays = new HashSet<>(jdbc.queryForList("select cast(at at time zone 'Asia/Ho_Chi_Minh' as date) "
                    + "from student_pet_ledger where tenant_id = :t and student_id = :s and kind = 'DAY'", key, LocalDate.class));
            jdbc.query(HAND_IN_DAYS, facts, (rs, n) -> Event.day(instant(rs, "at"))).stream()
                    .filter(e -> !writtenDays.contains(PetEngine.day(e.at()))).forEach(events::add);
        }
        // The admin's PET pause: what happened inside it gives and takes nothing, now or later.
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.PET);
        events.removeIf(e -> RankSeasons.paused(pauses, e.at()));
        LocalDate yesterday = LocalDate.now(LeaderboardXp.ZONE).minusDays(1);
        // A hatched PET without a settled day (written before V219 or by hand) starts counting today.
        LocalDate hungerDay = stored.hungerDay() == null ? yesterday : stored.hungerDay();
        if (events.isEmpty() && !(start.hatched() && hungerDay.isBefore(yesterday))) return;

        LocalDate from = start.hatched() ? hungerDay.plusDays(1) : null;
        for (Event e : events) from = min(from, PetEngine.day(e.at()));
        if (!events.isEmpty() && start.streakDay() != null) from = min(from, start.streakDay().plusDays(1));
        boolean none = from == null || from.isAfter(yesterday);
        Set<LocalDate> open = none ? new HashSet<>() : openDays(key, from, yesterday, false);
        Set<LocalDate> due = none ? new HashSet<>() : openDays(key, from, yesterday, true);
        java.util.function.Predicate<LocalDate> paused = d -> RankSeasons.touches(pauses, d.atStartOfDay(LeaderboardXp.ZONE).toInstant(),
                d.plusDays(1).atStartOfDay(LeaderboardXp.ZONE).toInstant());
        open.removeIf(paused);
        due.removeIf(paused);

        Result result = PetEngine.run(start, events, due);
        State state = result.state();
        Hunger hunger = new Hunger(state.fullness(), stored.hungryDays());
        LocalDate settled = null;
        if (state.hatched()) {
            LocalDate after = start.hatched() ? hungerDay : PetEngine.day(state.hatchedAt());
            hunger = PetEngine.hunger(state.fullness(), stored.hungryDays(),
                    open.stream().filter(d -> d.isAfter(after) && !d.isAfter(yesterday)).count());
            settled = after.isAfter(yesterday) ? after : yesterday;
        }
        List<SqlParameterSource> ledger = new ArrayList<>(result.rows().stream().map(row -> ledgerRow(key, row)).toList());
        boolean leaves = state.hatched() && hunger.hungryDays() >= PetEngine.LEAVE_AFTER_DAYS;
        Instant now = Instant.now();
        if (leaves) {
            // Ledger stays final: the leaving is a row that takes the warmth and growth back to a new egg.
            ledger.add(new MapSqlParameterSource(key.getValues())
                    .addValue("id", StudentRankService.id(tenantId, studentId, "pet", "left", state.hatchedAt().toString()))
                    .addValue("assignment", null).addValue("kind", "LEFT").addValue("score", null).addValue("late", false)
                    .addValue("early", false).addValue("warmth", -state.warmth()).addValue("growth", -state.growth()).addValue("seeds", 0)
                    .addValue("bonus", 0).addValue("at", offset(now)).addValue("streak", null));
        }
        jdbc.batchUpdate("""
                insert into student_pet_ledger (id, tenant_id, student_id, assignment_id, kind, score10, late, early, warmth_delta,
                    growth_delta, seeds_delta, bonus_pct, at, streak)
                values (:id, :t, :s, :assignment, :kind, :score, :late, :early, :warmth, :growth, :seeds, :bonus, cast(:at as timestamptz),
                    cast(:streak as integer))
                """, ledger.toArray(SqlParameterSource[]::new));
        jdbc.update("""
                update student_pet set warmth = :warmth, hatched_at = cast(:hatchedAt as timestamptz), growth = :growth, seeds = :seeds,
                    sad = :sad, fullness = :fullness, streak = :streak, streak_day = cast(:streakDay as date),
                    hunger_day = cast(:hungerDay as date), hungry_days = :hungryDays,
                    species = case when :leaves then null else species end, name = case when :leaves then null else name end,
                    left_species = case when :leaves then species else left_species end,
                    left_name = case when :leaves then name else left_name end,
                    left_stage = case when :leaves then :leftStage else left_stage end,
                    left_days = case when :leaves then :leftDays else left_days end,
                    left_at = case when :leaves then cast(:now as timestamptz) else left_at end, updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("warmth", leaves ? 0 : state.warmth())
                .addValue("hatchedAt", leaves ? null : offset(state.hatchedAt())).addValue("growth", leaves ? 0 : state.growth())
                .addValue("seeds", state.seeds()).addValue("sad", !leaves && state.sad()).addValue("fullness", leaves ? 100 : hunger.fullness())
                .addValue("streak", state.streak()).addValue("streakDay", state.streakDay()).addValue("hungerDay", leaves ? null : settled)
                .addValue("hungryDays", leaves ? 0 : hunger.hungryDays()).addValue("leaves", leaves)
                .addValue("leftStage", PetEngine.stage(state.growth()))
                .addValue("leftDays", state.hatched() ? (int) ChronoUnit.DAYS.between(PetEngine.day(state.hatchedAt()), PetEngine.day(now)) : 0)
                .addValue("now", offset(now)));
    }

    /** The viewer's PET, brought up to date first; an egg at 0 degrees before any fact. */
    @Transactional
    public StudentPetResponse myPet(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId, Season.at(Instant.now()));
        return read(tenantId, studentId);
    }

    /**
     * Once after the hatch, or again after V232 cleared a species without a 3D counterpart (the name then stays unless a new one comes).
     * BUG-097: the first pick (no PET has left yet) is free among {@link PetEngine#STARTER}; any later egg ignores {@code species} and
     * is drawn here.
     */
    @Transactional
    public StudentPetResponse choose(String tenantId, String userId, String species, String name) {
        String studentId = requireStudent(tenantId, userId);
        String trimmed = name == null || name.isBlank() ? null : name.strip();
        if (trimmed != null && trimmed.length() > NAME_MAX) throw new BadRequestException("The PET name is too long.");
        MapSqlParameterSource key = key(tenantId, studentId);
        Boolean firstPick = jdbc.query("select left_at is null " + ROW + " and hatched_at is not null and species is null for update", key,
                rs -> rs.next() ? rs.getBoolean(1) : null);
        if (firstPick == null) throw new ConflictException("The PET is not hatched yet or was already chosen.");
        if (firstPick && (species == null || !PetEngine.STARTER.contains(species))) {
            throw new BadRequestException("The first PET is one of the starter species.");
        }
        jdbc.update("""
                update student_pet set species = :species, name = coalesce(cast(:name as varchar), name), updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("species", firstPick ? species : PetEngine.draw(DRAW))
                .addValue("name", trimmed));
        return read(tenantId, studentId);
    }

    /** One seed: +25 fullness (only when not full), no growth; it ends a run of hungry days. */
    @Transactional
    public StudentPetResponse feed(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        MapSqlParameterSource key = key(tenantId, studentId);
        Instant now = Instant.now();
        int[] pet = jdbc.query("select fullness, seeds " + ROW + " and hatched_at is not null for update", key,
                rs -> rs.next() ? new int[] {rs.getInt(1), rs.getInt(2)} : null);
        if (pet == null) throw new ConflictException("The PET is not hatched yet.");
        if (seasons.pausedNow(tenantId, RankSeasons.PET)) throw new ConflictException("The PET is paused.");
        if (pet[1] < 1) throw new ConflictException("No seeds left.");
        if (pet[0] >= 100) throw new ConflictException("The PET is full.");
        jdbc.update("""
                update student_pet set fullness = :fullness, fed_at = cast(:now as timestamptz), seeds = seeds - 1, hungry_days = 0,
                    updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("fullness", Math.min(100, pet[0] + PetEngine.FEED_FULLNESS))
                .addValue("now", offset(now)));
        jdbc.update("""
                insert into student_pet_ledger (id, tenant_id, student_id, kind, seeds_delta, at)
                values (:id, :t, :s, 'FEED', -1, cast(:now as timestamptz))
                """, new MapSqlParameterSource(key.getValues()).addValue("id", UUID.randomUUID().toString()).addValue("now", offset(now)));
        return read(tenantId, studentId);
    }

    private StudentPetResponse read(String tenantId, String studentId) {
        MapSqlParameterSource key = key(tenantId, studentId);
        LocalDate today = LocalDate.now(LeaderboardXp.ZONE);
        StudentPetResponse pet = jdbc.query("select * " + ROW, key, rs -> {
            if (!rs.next()) return null;
            State state = new State(rs.getInt("warmth"), instant(rs, "hatched_at"), rs.getInt("growth"), rs.getInt("seeds"), rs.getBoolean("sad"),
                    rs.getInt("fullness"), rs.getInt("streak"), rs.getObject("streak_day", LocalDate.class));
            int stage = PetEngine.stage(state.growth());
            Instant leftAt = instant(rs, "left_at");
            PetLeftResponse left = leftAt == null ? null
                    : new PetLeftResponse(rs.getString("left_species"), rs.getString("left_name"), rs.getInt("left_stage"),
                            rs.getInt("left_days"), text(leftAt));
            return new StudentPetResponse(state.warmth(), state.hatched(), text(state.hatchedAt()), rs.getString("species"), rs.getString("name"),
                    state.growth(), stage, PetEngine.STAGE_FROM.get(stage - 1),
                    stage < PetEngine.STAGE_FROM.size() ? PetEngine.STAGE_FROM.get(stage) : null, PetEngine.bonusPct(state), state.seeds(),
                    state.hatched() ? state.fullness() : 0, state.sad(), null, List.of(), state.streak(),
                    state.streakDay() == null ? null : List.of(state.streakDay().toString()), rs.getInt("hungry_days"), left,
                    PetEngine.HATCH_UNITS, rs.getString("species") == null && leftAt == null, false);
        });
        if (pet == null) {
            return new StudentPetResponse(0, false, null, null, null, 0, 1, 0, PetEngine.STAGE_FROM.get(1), 0, 0, 0, false, null, List.of(), 0,
                    List.of(), 0, null, PetEngine.HATCH_UNITS, true, seasons.pausedNow(tenantId, RankSeasons.PET));
        }
        // The streak shown now: broken once a day with open work went by without a hand-in.
        int streak = 0;
        if (pet.streakDays() != null) {
            LocalDate last = LocalDate.parse(pet.streakDays().getFirst());
            Set<LocalDate> open = last.isBefore(today.minusDays(1)) ? openDays(key, last.plusDays(1), today.minusDays(1), true) : new HashSet<>();
            // Days in a PET pause never break the streak, as in append().
            List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.PET);
            open.removeIf(d -> RankSeasons.touches(pauses, d.atStartOfDay(LeaderboardXp.ZONE).toInstant(),
                    d.plusDays(1).atStartOfDay(LeaderboardXp.ZONE).toInstant()));
            streak = last.equals(today) || PetEngine.keepsStreak(last, today, open) ? pet.streak() : 0;
        }
        List<String> streakDays = jdbc.queryForList("""
                select distinct cast(timezone(:zone, at) as date) as day from student_pet_ledger
                where tenant_id = :t and student_id = :s and kind = 'SUBMIT' and at >= cast(:from as timestamp) at time zone :zone
                order by day
                """, new MapSqlParameterSource(key.getValues()).addValue("zone", LeaderboardXp.ZONE.getId())
                .addValue("from", today.minusDays(STREAK_STRIP_DAYS - 1)), LocalDate.class).stream().map(LocalDate::toString).toList();
        PetHatchStatsResponse stats = !pet.hatched() ? null : jdbc.query("""
                select count(*) filter (where not l.late), avg(l.score10), count(*) filter (where l.early)
                from student_pet_ledger l join student_pet p on p.tenant_id = l.tenant_id and p.student_id = l.student_id
                where l.tenant_id = :t and l.student_id = :s and l.kind = 'SUBMIT' and l.at <= p.hatched_at
                  and (p.left_at is null or l.at > p.left_at)
                """, key, rs -> {
            rs.next();
            Object average = rs.getObject(2);
            return new PetHatchStatsResponse(rs.getInt(1), average == null ? null : Math.round(((Number) average).doubleValue() * 10) / 10.0, rs.getInt(3));
        });
        List<PetEventResponse> recent = jdbc.query("""
                select l.id, l.kind, l.assignment_id, a.title, l.warmth_delta, l.growth_delta, l.seeds_delta, l.bonus_pct, l.at, l.streak
                from student_pet_ledger l
                left join lms_assignments a on a.tenant_id = l.tenant_id and a.id = l.assignment_id
                where l.tenant_id = :t and l.student_id = :s
                order by l.at desc, l.id desc limit %d
                """.formatted(RECENT), key, (rs, n) -> new PetEventResponse(rs.getString("id"), rs.getString("kind"), rs.getString("assignment_id"),
                rs.getString("title"), rs.getInt("warmth_delta"), rs.getInt("growth_delta"), rs.getInt("seeds_delta"), rs.getInt("bonus_pct"),
                text(instant(rs, "at")), (Integer) rs.getObject("streak")));
        return new StudentPetResponse(pet.warmth(), pet.hatched(), pet.hatchedAt(), pet.species(), pet.name(), pet.growth(), pet.stage(),
                pet.stageFrom(), pet.nextStageAt(), pet.bonusPct(), pet.seeds(), pet.fullness(), pet.sad(), stats, recent, streak, streakDays,
                pet.hungryDays(), pet.leftPet(), pet.hatchWarmth(), pet.firstPick(),
                seasons.pausedNow(tenantId, RankSeasons.PET));
    }

    private Set<LocalDate> openDays(MapSqlParameterSource key, LocalDate from, LocalDate to, boolean dueOnly) {
        return new HashSet<>(jdbc.queryForList(OPEN_DAYS, new MapSqlParameterSource(key.getValues()).addValue("from", from).addValue("to", to)
                .addValue("zone", LeaderboardXp.ZONE.getId()).addValue("states", LmsStatePolicy.completedAttemptStates())
                .addValue("dueOnly", dueOnly), LocalDate.class));
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a == null || b.isBefore(a) ? b : a;
    }

    private static Event event(ResultSet rs) throws SQLException {
        String assignmentId = rs.getString("assignment_id");
        Instant at = instant(rs, "at");
        if ("MISSED".equals(rs.getString("kind"))) return Event.missed(assignmentId, at);
        Instant opened = instant(rs, "opened_at");
        Object score = rs.getObject("score");
        Object max = rs.getObject("max_score");
        Object percent = rs.getObject("percent");
        double score10 = StudentRankService.score10(score == null ? null : ((Number) score).doubleValue(),
                max == null ? null : ((Number) max).doubleValue(), percent == null ? null : ((Number) percent).doubleValue());
        return Event.submit(assignmentId, at, score10, rs.getBoolean("late"),
                opened != null && at.isBefore(opened.plus(PetEngine.EARLY_WITHIN)));
    }

    private static SqlParameterSource ledgerRow(MapSqlParameterSource key, Row row) {
        Event event = row.event();
        boolean submit = "SUBMIT".equals(event.kind());
        boolean streak = "STREAK".equals(event.kind());
        String t = (String) key.getValue("t");
        String s = (String) key.getValue("s");
        // A streak or DAY row has no assignment: one per student and local day.
        String id = streak ? StudentRankService.id(t, s, "pet", "streak", PetEngine.day(event.at()).toString())
                : "DAY".equals(event.kind()) ? StudentRankService.id(t, s, "pet", "day", PetEngine.day(event.at()).toString())
                : StudentRankService.id(t, s, "pet", event.assignmentId(), event.kind());
        return new MapSqlParameterSource(key.getValues()).addValue("id", id)
                .addValue("assignment", event.assignmentId()).addValue("kind", event.kind()).addValue("score", submit ? event.score10() : null)
                .addValue("late", event.late()).addValue("early", event.early()).addValue("warmth", row.warmthDelta())
                .addValue("growth", row.growthDelta()).addValue("seeds", row.seedsDelta()).addValue("bonus", row.bonusPct())
                .addValue("at", offset(event.at())).addValue("streak", streak ? row.streak() : null);
    }

    private String requireStudent(String tenantId, String userId) {
        StudentIdentity student = identities.byAuthUser(tenantId, userId);
        if (!student.exists()) throw new ResourceNotFoundException("Authenticated student was not found.");
        return student.studentId();
    }

    private static MapSqlParameterSource key(String tenantId, String studentId) {
        return new MapSqlParameterSource("t", tenantId).addValue("s", studentId);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime offset(Instant at) {
        return at == null ? null : OffsetDateTime.ofInstant(at, LeaderboardXp.ZONE);
    }

    private static String text(Instant at) {
        return at == null ? null : offset(at).toString();
    }
}
