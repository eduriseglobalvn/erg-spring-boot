package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetHatchStatsResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetLeftResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RestingPetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Egg;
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
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The student PET (V215, V219, eggs V241): appends the rank facts to its ledger with {@link PetEngine}, and the student's own reads
 * and actions. student_pet is the companion, or the egg that comes before it; eggs bought in the shop wait in student_pet_egg, and one
 * more PET rests in student_pet_rest (no hunger, no growth, no bonus).
 */
@Service
public class StudentPetService {

    static final int RECENT = 10;
    static final int NAME_MAX = 20;
    static final int STREAK_STRIP_DAYS = 7;

    private static final String ROW = "from student_pet where tenant_id = :t and student_id = :s";
    private static final String EGG = "from student_pet_egg where tenant_id = :t and student_id = :s";
    private static final String REST = "from student_pet_rest where tenant_id = :t and student_id = :s";
    private static final Random DRAW = new SecureRandom();

    /**
     * Local days in [from, to] on which the student had open work: an assignment of theirs with a due date, open by the day's end,
     * not due before the day, and not handed in by the day's end. Same recipients rule as {@link RankFacts#FACTS}.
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

    /**
     * The stored streak of each student and, one row per day, the days since its last day on which work of theirs fell due
     * unsubmitted: {@link #OPEN_DAYS} with dueOnly, for many students in one statement. Params t, ids, today, zone, states.
     */
    private static final String STREAKS = """
            select p.student_id, p.streak, p.streak_day, due.day
            from student_pet p
            left join lateral (
                select distinct w.day
                from lms_assignments asg
                cross join lateral (select cast(timezone(:zone, asg.due_at) as date) as day) w
                where asg.tenant_id = p.tenant_id and asg.due_at is not null
                  and lower(asg.status) in ('assigned', 'active', 'published')
                  and asg.due_at >= cast(p.streak_day + 1 as timestamp) at time zone :zone
                  and asg.due_at < cast(:today as timestamp) at time zone :zone
                  and coalesce(asg.start_at, asg.created_at) < cast(w.day + 1 as timestamp) at time zone :zone
                  and (exists (select 1 from assignment_recipients r
                               where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id and r.student_id = p.student_id)
                       or lower(coalesce(asg.recipient_mode, 'class')) = 'class'
                          and not exists (select 1 from assignment_recipients r where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id)
                          and exists (select 1 from lms_students st where st.tenant_id = asg.tenant_id and st.id = p.student_id
                                        and st.academic_class_id = asg.academic_class_id))
                  and not exists (select 1 from lms_attempts a
                                  where a.tenant_id = asg.tenant_id and a.assignment_id = asg.id and a.student_id = p.student_id
                                    and a.submitted_at < cast(w.day + 1 as timestamp) at time zone :zone
                                    and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0)
            ) due on true
            where p.tenant_id = :t and p.student_id in (:ids) and p.streak > 0 and p.streak_day is not null
            """;

    private final LmsStudentIdentityLookup identities;
    private final NamedParameterJdbcTemplate jdbc;
    private final RankSeasons seasons;
    private final Clock clock;

    public StudentPetService(LmsStudentIdentityLookup identities, JdbcTemplate jdbc, Clock clock) {
        this.identities = identities;
        this.clock = clock;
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
            return new Stored(new State(rs.getInt("warmth"), PetEngine.need(rs.getString("egg_rarity")), instant(rs, "hatched_at"),
                    rs.getInt("growth"), rs.getInt("seeds"),
                    rs.getBoolean("sad"), rs.getInt("fullness"), rs.getInt("streak"), rs.getObject("streak_day", LocalDate.class)),
                    rs.getObject("hunger_day", LocalDate.class), rs.getInt("hungry_days"), rs.getString("species"), rs.getString("name"));
        });
        State start = stored.state();
        Set<String> written = new HashSet<>(jdbc.query("select assignment_id || '|' || kind from student_pet_ledger "
                + "where tenant_id = :t and student_id = :s and assignment_id is not null", key, (rs, n) -> rs.getString(1)));
        MapSqlParameterSource facts = StudentRankService.factParams(tenantId, studentId, season.start().toOffsetDateTime(),
                season.end().toOffsetDateTime());
        List<Event> events = new ArrayList<>(jdbc.query(RankFacts.FACTS, facts, (rs, n) -> event(rs)).stream()
                .filter(e -> !written.contains(e.assignmentId() + "|" + e.kind()) && !written.contains(e.assignmentId() + "|SUBMIT"))
                .toList());
        // Self-study fills the egg too: correct answers as the rank counts them (score x questions when no per-answer rows).
        List<PracticeRun> runs = jdbc.query(RankFacts.WALLET_PRACTICES, facts, (rs, n) -> new PracticeRun(
                rs.getString("assignment_id"), instant(rs, "at"), rs.getString("quiz_id") + "|" + rs.getInt("part"),
                practiceCorrect(rs), rs.getLong("answer_count") == 0));
        // Self-study written with 0 before the score fallback existed: topped up once (PRACFIX).
        Set<String> zeroWritten = new HashSet<>(jdbc.queryForList("select assignment_id from student_pet_ledger where tenant_id = :t "
                + "and student_id = :s and kind = 'PRACTICE' and warmth_delta = 0 and score10 is null and assignment_id is not null", key, String.class));
        practiceEvents(runs, zeroWritten).stream().filter(e -> !written.contains(e.assignmentId() + "|" + e.kind())).forEach(events::add);
        // The admin's PET pause: what happened inside it gives and takes nothing, now or later.
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.PET);
        events.removeIf(e -> RankSeasons.paused(pauses, e.at()));
        LocalDate yesterday = LocalDate.now(clock.withZone(LeaderboardXp.ZONE)).minusDays(1);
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

        // Self-study EXP already given on the days of the new events, for the daily cap.
        java.util.Map<LocalDate, Integer> practised = new java.util.HashMap<>();
        events.stream().map(e -> PetEngine.day(e.at())).min(LocalDate::compareTo).ifPresent(first -> jdbc.query("""
                select cast(timezone(:zone, at) as date) as day, sum(growth_delta) as exp from student_pet_ledger
                where tenant_id = :t and student_id = :s and kind = 'PRACTICE' and growth_delta > 0
                  and at >= cast(:from as timestamp) at time zone :zone group by 1
                """, new MapSqlParameterSource(key.getValues()).addValue("zone", LeaderboardXp.ZONE.getId()).addValue("from", first),
                rs -> { practised.put(rs.getObject("day", LocalDate.class), rs.getInt("exp")); }));
        Result result = PetEngine.run(start, events, due, practised);
        State state = result.state();
        Hunger hunger = new Hunger(state.fullness(), stored.hungryDays());
        LocalDate settled = null;
        if (state.hatched()) {
            LocalDate after = start.hatched() ? hungerDay : PetEngine.day(state.hatchedAt());
            // Hunger waits until the student has met the PET: a backfill can hatch it days ago.
            if (start.hatched() && stored.species() != null) {
                hunger = PetEngine.hunger(state.fullness(), stored.hungryDays(),
                        open.stream().filter(d -> d.isAfter(after) && !d.isAfter(yesterday)).count());
            } else if (!start.hatched()) {
                hunger = new Hunger(100, 0);
            }
            settled = after.isAfter(yesterday) ? after : yesterday;
        }
        // No correct answer is lost: what the companion's egg did not take pours into the bought eggs, then the bank.
        int spare = events.stream().mapToInt(Event::correct).sum() - result.rows().stream().mapToInt(Row::warmthDelta).sum();
        if (spare > 0) pour(key, spare);
        List<SqlParameterSource> ledger = new ArrayList<>(result.rows().stream().map(row -> ledgerRow(key, row)).toList());
        // Owner 24/12/2026: a starved PET no longer leaves; it sleeps at 0 and the next hand-in wakes it.
        boolean handedIn = events.stream().anyMatch(e -> "SUBMIT".equals(e.kind()));
        if (state.hatched() && handedIn && hunger.hungryDays() >= PetEngine.SLEEP_AFTER_DAYS) {
            hunger = new Hunger(Math.max(hunger.fullness(), PetEngine.WAKE_FULLNESS), 0);
        }
        Instant back = PetEngine.comeback(start.streakDay(), events);
        if (back != null && gift(key, season)) {
            ledger.add(new MapSqlParameterSource(key.getValues())
                    .addValue("id", StudentRankService.id(tenantId, studentId, "pet", "gift", back.toString()))
                    .addValue("assignment", null).addValue("kind", "GIFT").addValue("score", null).addValue("late", false)
                    .addValue("early", false).addValue("warmth", 0).addValue("growth", 0).addValue("seeds", 0)
                    .addValue("bonus", 0).addValue("at", offset(back)).addValue("streak", null));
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
                    hunger_day = cast(:hungerDay as date), hungry_days = :hungryDays, updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("warmth", state.warmth())
                .addValue("hatchedAt", offset(state.hatchedAt())).addValue("growth", state.growth())
                .addValue("seeds", state.seeds()).addValue("sad", state.sad()).addValue("fullness", hunger.fullness())
                .addValue("streak", state.streak()).addValue("streakDay", state.streakDay()).addValue("hungerDay", settled)
                .addValue("hungryDays", hunger.hungryDays()));
    }

    /**
     * The comeback gift: a random egg into a free slot, at most {@link PetEngine#COMEBACKS_PER_SEASON} a season.
     * shortcut: with the slots full the gift is skipped, not queued; queue it if students complain.
     */
    private boolean gift(MapSqlParameterSource key, Season season) {
        int given = jdbc.queryForObject("select count(*) from student_pet_ledger where tenant_id = :t and student_id = :s and kind = 'GIFT' "
                + "and at >= cast(:from as timestamptz)", new MapSqlParameterSource(key.getValues())
                .addValue("from", season.start().toOffsetDateTime()), Integer.class);
        int held = jdbc.queryForObject("select count(*) " + ROW + " and hatched_at is null", key, Integer.class)
                + jdbc.queryForObject("select count(*) " + EGG, key, Integer.class);
        if (given >= PetEngine.COMEBACKS_PER_SEASON || held >= PetEngine.EGG_SLOTS) return false;
        Egg egg = PetEngine.randomEgg(DRAW);
        jdbc.update("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need) values (:id, :t, :s, :element, :rarity, :need)",
                new MapSqlParameterSource(key.getValues()).addValue("id", UUID.randomUUID().toString()).addValue("element", egg.element())
                        .addValue("rarity", egg.rarity()).addValue("need", PetEngine.need(egg.rarity())));
        pour(key, 0);
        return true;
    }

    /**
     * Adds {@code extra} correct answers to the bank and pours the bank into the bought eggs, the chosen one first, then oldest
     * ({@link PetEngine#fill}); the first egg still not full becomes the incubating one, so eggs follow each other without a tap.
     */
    private void pour(MapSqlParameterSource key, int extra) {
        int bank = jdbc.queryForObject("select answer_bank " + ROW + " for update", key, Integer.class) + extra;
        List<PetEggResponse> eggs = jdbc.query("select * " + EGG + " order by incubating desc, created_at, id for update", key, (rs, n) -> egg(rs));
        PetEngine.Fill fill = PetEngine.fill(eggs.stream().map(PetEggResponse::warmth).toList(),
                eggs.stream().map(PetEggResponse::need).toList(), bank);
        jdbc.update("update student_pet_egg set incubating = false where tenant_id = :t and student_id = :s and incubating", key);
        for (int i = 0; i < eggs.size(); i++) {
            jdbc.update("update student_pet_egg set warmth = :warmth, incubating = :on where tenant_id = :t and student_id = :s and id = :id",
                    new MapSqlParameterSource(key.getValues()).addValue("warmth", fill.warmth().get(i)).addValue("on", i == fill.incubating())
                            .addValue("id", eggs.get(i).id()));
        }
        jdbc.update("update student_pet set answer_bank = :bank where tenant_id = :t and student_id = :s",
                new MapSqlParameterSource(key.getValues()).addValue("bank", fill.bank()));
    }

    /** Makes the resting PET, if any, the companion; it is not owed the days it rested. */
    private boolean wake(MapSqlParameterSource key, LocalDate yesterday) {
        int woken = jdbc.update("""
                update student_pet p set species = r.species, name = r.name, growth = r.growth, hatched_at = r.hatched_at, fullness = r.fullness,
                    sad = r.sad, hungry_days = 0, hunger_day = cast(:day as date), updated_at = now()
                from student_pet_rest r
                where p.tenant_id = :t and p.student_id = :s and r.tenant_id = p.tenant_id and r.student_id = p.student_id
                """, new MapSqlParameterSource(key.getValues()).addValue("day", yesterday));
        if (woken > 0) jdbc.update("delete " + REST, key);
        return woken > 0;
    }

    private static PetEggResponse egg(ResultSet rs) throws SQLException {
        return new PetEggResponse(rs.getString("id"), rs.getString("element"), rs.getString("rarity"), rs.getInt("warmth"), rs.getInt("need"),
                rs.getBoolean("incubating"));
    }

    /**
     * The streak each student sees now, by student id (absent = 0): the stored one, or 0 once a day on which work of theirs fell
     * due went by without a hand-in. The one rule for the PET and for every class board (#279: the boards counted calendar days
     * with any attempt, so the podium said 12 where the sidebar said 2).
     */
    @Transactional(readOnly = true)
    public Map<String, Integer> streaks(String tenantId, Collection<String> studentIds) {
        if (studentIds.isEmpty()) return Map.of();
        LocalDate today = LocalDate.now(clock.withZone(LeaderboardXp.ZONE));
        Map<String, Integer> stored = new HashMap<>();
        Map<String, LocalDate> last = new HashMap<>();
        Map<String, Set<LocalDate>> due = new HashMap<>();
        jdbc.query(STREAKS, new MapSqlParameterSource("t", tenantId).addValue("ids", studentIds).addValue("today", today)
                .addValue("zone", LeaderboardXp.ZONE.getId()).addValue("states", LmsStatePolicy.completedAttemptStates()), rs -> {
            String id = rs.getString("student_id");
            stored.put(id, rs.getInt("streak"));
            last.put(id, rs.getObject("streak_day", LocalDate.class));
            LocalDate day = rs.getObject("day", LocalDate.class);
            if (day != null) due.computeIfAbsent(id, key -> new HashSet<>()).add(day);
        });
        if (!due.isEmpty()) {
            // Days in a PET pause never break the streak, as in append().
            List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.PET);
            due.values().forEach(days -> days.removeIf(d -> RankSeasons.touches(pauses, d.atStartOfDay(LeaderboardXp.ZONE).toInstant(),
                    d.plusDays(1).atStartOfDay(LeaderboardXp.ZONE).toInstant())));
        }
        Map<String, Integer> shown = new HashMap<>();
        stored.forEach((id, streak) -> {
            LocalDate day = last.get(id);
            if (day.equals(today) || PetEngine.keepsStreak(day, today, due.getOrDefault(id, Set.of()))) shown.put(id, streak);
        });
        return shown;
    }

    /** The viewer's PET, brought up to date first; an egg at 0 degrees before any fact. */
    @Transactional
    public StudentPetResponse myPet(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId, Season.at(clock.instant()));
        return read(tenantId, studentId);
    }

    /**
     * Once after the hatch, or again after V232 cleared a species without a 3D counterpart (the name then stays unless a new one comes).
     * BUG-097: the first egg (no rarity) ends in a free pick among {@link PetEngine#STARTER}; any later egg ignores {@code species} and
     * is drawn here from its element and rarity.
     */
    @Transactional
    public StudentPetResponse choose(String tenantId, String userId, String species, String name) {
        String studentId = requireStudent(tenantId, userId);
        String trimmed = petName(name);
        MapSqlParameterSource key = key(tenantId, studentId);
        Egg egg = jdbc.query("select egg_element, egg_rarity " + ROW + " and hatched_at is not null and species is null for update", key,
                rs -> rs.next() ? new Egg(rs.getString(1), rs.getString(2)) : null);
        if (egg == null) throw new ConflictException("The PET is not hatched yet or was already chosen.");
        boolean firstPick = egg.rarity() == null;
        if (firstPick && (species == null || !PetEngine.STARTER.contains(species))) {
            throw new BadRequestException("The first PET is one of the starter species.");
        }
        String chosen = firstPick ? species : PetEngine.hatch(egg, DRAW);
        jdbc.update("""
                update student_pet set species = :species, name = coalesce(cast(:name as varchar), name),
                    hunger_day = greatest(hunger_day, cast(:day as date)), updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("species", chosen)
                .addValue("name", trimmed).addValue("day", LocalDate.now(clock.withZone(LeaderboardXp.ZONE)).minusDays(1)));
        collect(key, chosen);
        return read(tenantId, studentId);
    }

    /** The collection: a species once hatched stays, whatever happens to the PET. */
    private void collect(MapSqlParameterSource key, String species) {
        jdbc.update("insert into student_pet_species (tenant_id, student_id, species) values (:t, :s, :species) on conflict do nothing",
                new MapSqlParameterSource(key.getValues()).addValue("species", species));
    }

    private static String petName(String name) {
        String trimmed = name == null || name.isBlank() ? null : name.strip();
        if (trimmed != null && trimmed.length() > NAME_MAX) throw new BadRequestException("The PET name is too long.");
        return trimmed;
    }

    /** A bought egg into a free slot; it starts with the banked answers. {@code rarity} null rolls it. The wallet calls it after its append. */
    PetEggResponse addEgg(String tenantId, String studentId, String rarity, boolean weekly) {
        MapSqlParameterSource key = key(tenantId, studentId);
        if (seasons.pausedNow(tenantId, RankSeasons.PET)) throw new ConflictException("The PET is paused.");
        int held = jdbc.queryForObject("select count(*) " + ROW + " and hatched_at is null", key, Integer.class)
                + jdbc.queryForObject("select count(*) " + EGG, key, Integer.class);
        if (held >= PetEngine.EGG_SLOTS) throw new ConflictException("The egg slots are full.");
        Egg egg = weekly ? PetEngine.weeklyEgg(LocalDate.now(clock.withZone(LeaderboardXp.ZONE)))
                : rarity == null ? PetEngine.randomEgg(DRAW) : PetEngine.egg(rarity, DRAW);
        PetEggResponse added = new PetEggResponse(UUID.randomUUID().toString(), egg.element(), egg.rarity(), 0, PetEngine.need(egg.rarity()), false);
        jdbc.update("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need) values (:id, :t, :s, :element, :rarity, :need)",
                new MapSqlParameterSource(key.getValues()).addValue("id", added.id()).addValue("element", added.element())
                        .addValue("rarity", added.rarity()).addValue("need", added.need()));
        pour(key, 0);
        return jdbc.query("select * " + EGG + " and id = :id", new MapSqlParameterSource(key.getValues()).addValue("id", added.id()), rs -> {
            rs.next();
            return egg(rs);
        });
    }

    /** Puts this egg first in line for the correct answers; the others keep theirs. While the companion is still an egg, it comes first. */
    @Transactional
    public StudentPetResponse incubateEgg(String tenantId, String userId, String eggId) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId, Season.at(clock.instant()));
        MapSqlParameterSource key = key(tenantId, studentId).addValue("id", eggId);
        if (jdbc.queryForList("select 1 " + ROW + " and hatched_at is not null", key).isEmpty()) {
            throw new ConflictException("The current egg hatches first.");
        }
        jdbc.update("update student_pet_egg set incubating = false where tenant_id = :t and student_id = :s and incubating", key);
        if (jdbc.update("update student_pet_egg set incubating = true where tenant_id = :t and student_id = :s and id = :id", key) == 0) {
            throw new ResourceNotFoundException("The egg was not found.");
        }
        return read(tenantId, studentId);
    }

    /** Hatches a full egg: its PET goes to the resting place, which must be free. */
    @Transactional
    public StudentPetResponse openEgg(String tenantId, String userId, String eggId, String name) {
        String studentId = requireStudent(tenantId, userId);
        String trimmed = petName(name);
        MapSqlParameterSource key = key(tenantId, studentId).addValue("id", eggId);
        PetEggResponse egg = jdbc.query("select * " + EGG + " and id = :id for update", key, rs -> rs.next() ? egg(rs) : null);
        if (egg == null) throw new ResourceNotFoundException("The egg was not found.");
        if (egg.warmth() < egg.need()) throw new ConflictException("The egg is not ready to hatch.");
        String hatched = PetEngine.hatch(new Egg(egg.element(), egg.rarity()), DRAW);
        int added = jdbc.update("insert into student_pet_rest (tenant_id, student_id, species, name) values (:t, :s, :species, :name) on conflict do nothing",
                new MapSqlParameterSource(key.getValues()).addValue("species", hatched).addValue("name", trimmed));
        if (added == 0) throw new ConflictException("Both PET places are taken.");
        collect(key, hatched);
        jdbc.update("delete " + EGG + " and id = :id", key);
        pour(key, 0);
        return read(tenantId, studentId);
    }

    /** The companion and the resting PET change places. */
    @Transactional
    public StudentPetResponse swap(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId, Season.at(clock.instant()));
        MapSqlParameterSource key = key(tenantId, studentId);
        MapSqlParameterSource companion = jdbc.query("select * " + ROW + " and hatched_at is not null and species is not null for update", key,
                rs -> !rs.next() ? null : new MapSqlParameterSource(key.getValues()).addValue("species", rs.getString("species"))
                        .addValue("name", rs.getString("name")).addValue("growth", rs.getInt("growth"))
                        .addValue("hatchedAt", rs.getObject("hatched_at", OffsetDateTime.class)).addValue("fullness", rs.getInt("fullness"))
                        .addValue("sad", rs.getBoolean("sad")));
        if (companion == null || !wake(key, LocalDate.now(clock.withZone(LeaderboardXp.ZONE)).minusDays(1))) {
            throw new ConflictException("There are not two PETs to swap.");
        }
        jdbc.update("""
                insert into student_pet_rest (tenant_id, student_id, species, name, growth, hatched_at, fullness, sad)
                values (:t, :s, :species, :name, :growth, :hatchedAt, :fullness, :sad)
                """, companion);
        return read(tenantId, studentId);
    }

    /** Lets the resting PET go for good, to free its place. */
    @Transactional
    public StudentPetResponse release(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        if (jdbc.update("delete " + REST, key(tenantId, studentId)) == 0) throw new ConflictException("There is no resting PET.");
        return read(tenantId, studentId);
    }

    /** One seed: +25 fullness (only when not full), no growth; it ends a run of hungry days. */
    @Transactional
    public StudentPetResponse feed(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        MapSqlParameterSource key = key(tenantId, studentId);
        Instant now = clock.instant();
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
        LocalDate today = LocalDate.now(clock.withZone(LeaderboardXp.ZONE));
        String weeklyElement = PetEngine.weeklyEgg(today).element();
        int weeklyDaysLeft = 8 - today.getDayOfWeek().getValue();
        StudentPetResponse pet = jdbc.query("select * " + ROW, key, rs -> {
            if (!rs.next()) return null;
            State state = new State(rs.getInt("warmth"), PetEngine.need(rs.getString("egg_rarity")), instant(rs, "hatched_at"),
                    rs.getInt("growth"), rs.getInt("seeds"), rs.getBoolean("sad"),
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
                    state.need(), rs.getString("species") == null && rs.getString("egg_rarity") == null, false,
                    rs.getString("egg_element"), rs.getString("egg_rarity"), List.of(), null, null, 0, rs.getInt("answer_bank"), List.of());
        });
        if (pet == null) {
            return new StudentPetResponse(0, false, null, null, null, 0, 1, 0, PetEngine.STAGE_FROM.get(1), 0, 0, 0, false, null, List.of(), 0,
                    List.of(), 0, null, PetEngine.STARTER_NEED, true, seasons.pausedNow(tenantId, RankSeasons.PET), null, null, List.of(), null,
                    weeklyElement, weeklyDaysLeft, 0, List.of());
        }
        // The streak shown now: broken once a day with work due went by without a hand-in.
        int streak = streaks(tenantId, List.of(studentId)).getOrDefault(studentId, 0);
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
                where l.tenant_id = :t and l.student_id = :s and (l.kind not in ('PRACTICE', 'PRACFIX') or l.warmth_delta > 0 or l.growth_delta > 0)
                order by l.at desc, l.id desc limit %d
                """.formatted(RECENT), key, (rs, n) -> new PetEventResponse(rs.getString("id"), rs.getString("kind"), rs.getString("assignment_id"),
                rs.getString("title"), rs.getInt("warmth_delta"), rs.getInt("growth_delta"), rs.getInt("seeds_delta"), rs.getInt("bonus_pct"),
                text(instant(rs, "at")), (Integer) rs.getObject("streak")));
        List<PetEggResponse> eggs = jdbc.query("select * " + EGG + " order by created_at, id", key, (rs, n) -> egg(rs));
        RestingPetResponse resting = jdbc.query("select species, name, growth " + REST, key, rs -> rs.next()
                ? new RestingPetResponse(rs.getString(1), rs.getString(2), rs.getInt(3), PetEngine.stage(rs.getInt(3))) : null);
        return new StudentPetResponse(pet.warmth(), pet.hatched(), pet.hatchedAt(), pet.species(), pet.name(), pet.growth(), pet.stage(),
                pet.stageFrom(), pet.nextStageAt(), pet.bonusPct(), pet.seeds(), pet.fullness(), pet.sad(), stats, recent, streak, streakDays,
                pet.hungryDays(), pet.leftPet(), pet.hatchWarmth(), pet.firstPick(),
                seasons.pausedNow(tenantId, RankSeasons.PET), pet.eggElement(), pet.eggRarity(), eggs, resting, weeklyElement, weeklyDaysLeft,
                pet.answerBank(), jdbc.queryForList("select species from student_pet_species where tenant_id = :t and student_id = :s "
                        + "order by first_at, species", key, String.class));
    }

    private Set<LocalDate> openDays(MapSqlParameterSource key, LocalDate from, LocalDate to, boolean dueOnly) {
        return new HashSet<>(jdbc.queryForList(OPEN_DAYS, new MapSqlParameterSource(key.getValues()).addValue("from", from).addValue("to", to)
                .addValue("zone", LeaderboardXp.ZONE.getId()).addValue("states", LmsStatePolicy.completedAttemptStates())
                .addValue("dueOnly", dueOnly), LocalDate.class));
    }

    /** A self-study hand-in: part = quiz|part; noAnswers: no per-answer rows, so its correct count is the score fallback. */
    record PracticeRun(String attemptId, Instant at, String part, int correct, boolean noAnswers) { }

    /**
     * One PRACTICE event per run. A retry adds only the correct answers beyond the best earlier run of the same part in the same
     * local week (Monday start, like the rank's weekly self-study reset), so repeating a part cannot be farmed.
     * shortcut: a run earlier than the season window is unseen, so a retry just after a season start may count in full.
     */
    static List<Event> practiceEvents(List<PracticeRun> runs, Set<String> zeroWritten) {
        java.util.Map<String, Integer> best = new java.util.HashMap<>();
        List<Event> events = new ArrayList<>();
        List<PracticeRun> ordered = runs.stream()
                .sorted(java.util.Comparator.comparing(PracticeRun::at).thenComparing(PracticeRun::attemptId)).toList();
        for (PracticeRun r : ordered) {
            LocalDate week = r.at().atZone(LeaderboardXp.ZONE).toLocalDate()
                    .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
            String key = r.part() + "|" + week;
            int before = best.getOrDefault(key, 0);
            best.put(key, Math.max(before, r.correct()));
            // A part's first run of the week counts whole; a retry only what beats it.
            if (r.correct() <= before) continue;
            // Only a run without answer rows can have been written as 0 by the old code; its top-up has its own key.
            events.add(r.noAnswers() && zeroWritten.contains(r.attemptId())
                    ? new Event(r.attemptId(), "PRACFIX", r.at(), 0, false, false, r.correct() - before)
                    : Event.practice(r.attemptId(), r.at(), r.correct() - before));
        }
        return events;
    }

    /** Correct answers of a practice row, with the assigned work's fallback (score x questions) when there are no answer rows. */
    static int practiceCorrect(ResultSet rs) throws SQLException {
        double percent = rs.getDouble("percent");
        double score10 = StudentRankService.score10(null, null, rs.wasNull() ? null : percent);
        return StudentRankService.correct(rs.getLong("answer_count"), rs.getLong("correct_count"), rs.getInt("total_questions"), score10);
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
                opened != null && at.isBefore(opened.plus(PetEngine.EARLY_WITHIN)), StudentRankService.correct(rs, score10));
    }

    private static SqlParameterSource ledgerRow(MapSqlParameterSource key, Row row) {
        Event event = row.event();
        boolean submit = "SUBMIT".equals(event.kind());
        boolean streak = "STREAK".equals(event.kind());
        String t = (String) key.getValue("t");
        String s = (String) key.getValue("s");
        // A streak row has no assignment: one per student and local day.
        String id = streak ? StudentRankService.id(t, s, "pet", "streak", PetEngine.day(event.at()).toString())
                : StudentRankService.id(t, s, "pet", event.assignmentId(), event.kind());
        // score10 of a self-study row holds the correct answers it was written for: rows written before the score fallback have it null.
        Double score = submit ? Double.valueOf(event.score10()) : event.kind().startsWith("PRAC") ? Double.valueOf(event.correct()) : null;
        return new MapSqlParameterSource(key.getValues()).addValue("id", id)
                .addValue("assignment", event.assignmentId()).addValue("kind", event.kind()).addValue("score", score)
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
