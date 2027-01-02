package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.KeptPetResponse;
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
 * and actions. student_pet is the companion, or the egg that comes before it; eggs bought in the shop wait in student_pet_egg, and
 * every other PET stays in student_pet_kept (V274: no hunger, no growth, no bonus). The student picks which are on screen.
 */
@Service
public class StudentPetService {

    static final int RECENT = 10;
    static final int NAME_MAX = 20;
    static final int STREAK_STRIP_DAYS = 7;

    private static final String ROW = "from student_pet where tenant_id = :t and student_id = :s";
    private static final String EGG = "from student_pet_egg where tenant_id = :t and student_id = :s";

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

    private final LmsStudentIdentityLookup identities;
    private final NamedParameterJdbcTemplate jdbc;
    private final RankSeasons seasons;
    private final Clock clock;
    private final PetEggs eggs;
    private final KeptPets kept;
    private final StudentFactStamps stamps;

    public StudentPetService(LmsStudentIdentityLookup identities, JdbcTemplate jdbc, Clock clock) {
        this.identities = identities;
        this.clock = clock;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.seasons = new RankSeasons(jdbc);
        this.eggs = new PetEggs(this.jdbc, seasons, clock);
        this.kept = new KeptPets(this.jdbc);
        this.stamps = new StudentFactStamps(this.jdbc, clock);
    }

    private record Stored(State state, LocalDate hungerDay, int hungryDays, String species, String name) { }

    /**
     * Appends the facts of {@code season} not in the ledger yet (a MISSED after a written SUBMIT is skipped, like the rank), then
     * settles the hunger of the ended days; serialized per student by the row lock. Runs inside the rank recompute and before each read.
     * shortcut: only the given season is read, so a fact left unwritten at a season roll-over is dropped; widen the window if it matters.
     */
    @Transactional
    public void append(String tenantId, String studentId, Season season) {
        append(tenantId, studentId, season, stamps.now(tenantId, studentId, season.key()));
    }

    /** {@link #append} for a read: skipped, without the row lock, while the student has nothing new since the last one. */
    @Transactional
    public void refresh(String tenantId, String studentId, Season season) {
        String stamp = stamps.now(tenantId, studentId, season.key());
        if (!stamps.upToDate(tenantId, studentId, stamp)) append(tenantId, studentId, season, stamp);
    }

    private void append(String tenantId, String studentId, Season season, String stamp) {
        stamps.written(tenantId, studentId, stamp);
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
        List<Event> all = new ArrayList<>(jdbc.query(RankFacts.of(RankFacts.FACTS, studentId), facts, (rs, n) -> event(rs)));
        // Self-study warms the egg too: correct answers as the rank counts them (score x questions when no per-answer rows).
        List<PetEngine.PracticeRun> runs = jdbc.query(RankFacts.of(RankFacts.WALLET_PRACTICES, studentId), facts, (rs, n) -> new PetEngine.PracticeRun(
                rs.getString("assignment_id"), instant(rs, "at"), rs.getString("quiz_id") + "|" + rs.getInt("part"),
                practiceCorrect(rs), rs.getLong("answer_count") == 0,
                wasted(StudentRankService.practiceEvent(rs))));
        // Self-study written with 0 before the score fallback existed: topped up once (PRACFIX).
        Set<String> zeroWritten = new HashSet<>(jdbc.queryForList("select assignment_id from student_pet_ledger where tenant_id = :t "
                + "and student_id = :s and kind = 'PRACTICE' and warmth_delta = 0 and score10 is null and assignment_id is not null", key, String.class));
        all.addAll(PetEngine.practiceEvents(runs, zeroWritten));
        // The admin's PET pause: what happened inside it gives and takes nothing, now or later.
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.PET);
        all.removeIf(e -> RankSeasons.paused(pauses, e.at()));
        // The daily cap looks at written work too, so it holds across calls.
        List<Event> events = new ArrayList<>(PetEngine.capWarmth(all).stream().filter(e -> !written.contains(e.assignmentId() + "|" + e.kind())
                && !written.contains(e.assignmentId() + "|SUBMIT")).toList());
        LocalDate yesterday = LocalDate.now(clock.withZone(LeaderboardXp.ZONE)).minusDays(1);
        // A hatched PET without a settled day (written before V219 or by hand) starts counting today.
        LocalDate hungerDay = stored.hungerDay() == null ? yesterday : stored.hungerDay();
        if (events.isEmpty() && !(start.hatched() && hungerDay.isBefore(yesterday))) return;
        if (!events.isEmpty()) {
            List<RankEngine.Boost> speed = seasons.boosts(tenantId, RankSeasons.EGG_SPEED);
            events.replaceAll(e -> e.sped(speed));
        }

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
        Map<LocalDate, Integer> practised = new HashMap<>();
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
        List<LocalDate> hungry = List.of();
        if (state.hatched()) {
            LocalDate after = start.hatched() ? hungerDay : PetEngine.day(state.hatchedAt());
            // Hunger waits until the student has met the PET: a backfill can hatch it days ago.
            if (start.hatched() && stored.species() != null) {
                List<LocalDate> openDays = open.stream().filter(d -> d.isAfter(after) && !d.isAfter(yesterday)).sorted().toList();
                hunger = PetEngine.hunger(state.fullness(), stored.hungryDays(), openDays.size());
                // The days that took something, until the PET is at 0.
                hungry = openDays.stream().limit(Math.ceilDiv(state.fullness(), PetEngine.HUNGER_PER_DAY)).toList();
            } else if (!start.hatched()) {
                hunger = new Hunger(100, 0);
            }
            settled = after.isAfter(yesterday) ? after : yesterday;
        }
        // No degree is lost: what the companion's egg did not take pours into the bought eggs, then the bank.
        int spare = result.rows().stream().mapToInt(row -> row.event().warmth() - row.warmthDelta()).sum();
        if (spare > 0) pour(key, spare);
        List<SqlParameterSource> ledger = new ArrayList<>(result.rows().stream().map(row -> ledgerRow(key, row)).toList());
        // Owner 24/12/2026: a starved PET no longer leaves; it sleeps at 0 and the next hand-in wakes it.
        boolean handedIn = events.stream().anyMatch(e -> "SUBMIT".equals(e.kind()));
        if (state.hatched() && handedIn && hunger.hungryDays() >= PetEngine.SLEEP_AFTER_DAYS) {
            hunger = new Hunger(Math.max(hunger.fullness(), PetEngine.WAKE_FULLNESS), 0);
        }
        Instant back = PetEngine.comeback(start.streakDay(), events);
        if (back != null && gift(key, season, state.hatched())) {
            ledger.add(new MapSqlParameterSource(key.getValues())
                    .addValue("id", StudentRankService.id(tenantId, studentId, "pet", "gift", back.toString()))
                    .addValue("assignment", null).addValue("kind", "GIFT").addValue("score", null).addValue("late", false)
                    .addValue("early", false).addValue("warmth", 0).addValue("growth", 0).addValue("seeds", 0)
                    .addValue("bonus", 0).addValue("at", offset(back)).addValue("streak", null));
        }
        // So the student sees why the fullness dropped: one row a day, at its last second.
        jdbc.batchUpdate("insert into student_pet_ledger (id, tenant_id, student_id, kind, at) values (:id, :t, :s, 'HUNGER', "
                + "cast(:at as timestamptz)) on conflict (id) do nothing", hungry.stream().map(d -> new MapSqlParameterSource(key.getValues())
                .addValue("id", StudentRankService.id(tenantId, studentId, "pet", "hunger", d.toString()))
                .addValue("at", offset(d.plusDays(1).atStartOfDay(LeaderboardXp.ZONE).toInstant().minusSeconds(1)))).toArray(SqlParameterSource[]::new));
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
     * {@code hatched} is the state after this run: the stored row still shows an egg that has just hatched.
     * shortcut: with the slots full the gift is skipped, not queued; queue it if students complain.
     */
    private boolean gift(MapSqlParameterSource key, Season season, boolean hatched) {
        int given = jdbc.queryForObject("select count(*) from student_pet_ledger where tenant_id = :t and student_id = :s and kind = 'GIFT' "
                + "and at >= cast(:from as timestamptz)", new MapSqlParameterSource(key.getValues())
                .addValue("from", season.start().toOffsetDateTime()), Integer.class);
        int held = (hatched ? 0 : 1) + jdbc.queryForObject("select count(*) " + EGG, key, Integer.class);
        if (given >= PetEngine.COMEBACKS_PER_SEASON || held >= PetEngine.EGG_SLOTS) return false;
        eggs.add(key, PetEngine.TIERS, null);
        pour(key, 0);
        return true;
    }

    /**
     * Adds {@code extra} degrees to the bank and pours the bank into the bought eggs, the chosen one first, then oldest
     * ({@link PetEngine#fill}); the first egg still not full becomes the incubating one, so eggs follow each other without a tap.
     */
    private void pour(MapSqlParameterSource key, int extra) {
        int bank = jdbc.queryForObject("select answer_bank " + ROW + " for update", key, Integer.class) + extra;
        // The stored need, not the one shown: a climbing egg fills to what it really holds.
        record Filling(String id, int warmth, int need) { }
        List<Filling> eggs = jdbc.query("select id, warmth, need " + EGG + " order by incubating desc, created_at, id for update", key,
                (rs, n) -> new Filling(rs.getString(1), rs.getInt(2), rs.getInt(3)));
        PetEngine.Fill fill = PetEngine.fill(eggs.stream().map(Filling::warmth).toList(), eggs.stream().map(Filling::need).toList(), bank);
        jdbc.update("update student_pet_egg set incubating = false where tenant_id = :t and student_id = :s and incubating", key);
        for (int i = 0; i < eggs.size(); i++) {
            jdbc.update("update student_pet_egg set warmth = :warmth, incubating = :on where tenant_id = :t and student_id = :s and id = :id",
                    new MapSqlParameterSource(key.getValues()).addValue("warmth", fill.warmth().get(i)).addValue("on", i == fill.incubating())
                            .addValue("id", eggs.get(i).id()));
        }
        jdbc.update("update student_pet set answer_bank = :bank where tenant_id = :t and student_id = :s",
                new MapSqlParameterSource(key.getValues()).addValue("bank", fill.bank()));
    }

    /**
     * The streak each student sees now, by student id (absent = 0): the stored one, or 0 once a day on which work of theirs fell
     * due went by without a hand-in. The one rule for the PET and for every class board (#279: the boards counted calendar days
     * with any attempt, so the podium said 12 where the sidebar said 2).
     */
    @Transactional(readOnly = true)
    public Map<String, Integer> streaks(String tenantId, Collection<String> studentIds) {
        return PetStreaks.shown(jdbc, seasons, clock, tenantId, studentIds);
    }

    /** The viewer's PET, brought up to date first; an egg at 0 degrees before any fact. */
    @Transactional
    public StudentPetResponse myPet(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        refresh(tenantId, studentId, Season.at(clock.instant()));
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
        requireOpen(tenantId);
        String trimmed = petName(name);
        MapSqlParameterSource key = key(tenantId, studentId);
        Egg egg = jdbc.query("select egg_element, egg_rarity " + ROW + " and hatched_at is not null and species is null for update", key,
                rs -> rs.next() ? new Egg(rs.getString(1), rs.getString(2)) : null);
        if (egg == null) throw new ConflictException("The PET is not hatched yet or was already chosen.");
        boolean firstPick = egg.rarity() == null;
        if (firstPick && (species == null || !PetEngine.STARTER.contains(species))) {
            throw new BadRequestException("The first PET is one of the starter species.");
        }
        String chosen = firstPick ? species : PetEggs.hatch(egg);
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

    /**
     * A bought egg into a free slot; it starts with the banked answers. {@code rarity} null rolls it; {@code tet}: the Tết egg.
     * The wallet calls it after its append.
     */
    PetEggResponse addEgg(String tenantId, String studentId, boolean tet, String rarity) {
        if (tet && !PetEngine.tetOnSale(PetEngine.day(clock.instant()))) throw new ConflictException("The Tet egg is not on sale.");
        MapSqlParameterSource key = key(tenantId, studentId);
        requireOpen(tenantId);
        int held = jdbc.queryForObject("select count(*) " + ROW + " and hatched_at is null", key, Integer.class)
                + jdbc.queryForObject("select count(*) " + EGG, key, Integer.class);
        if (held >= PetEngine.EGG_SLOTS) throw new ConflictException("The egg slots are full.");
        String id = eggs.add(key, tet ? PetEngine.TET : PetEngine.TIERS, rarity);
        pour(key, 0);
        return jdbc.query("select * " + EGG + " and id = :id", new MapSqlParameterSource(key.getValues()).addValue("id", id), rs -> {
            rs.next();
            return PetEggs.shown(rs);
        });
    }

    /** Puts this egg first in line for the correct answers; the others keep theirs. While the companion is still an egg, it comes first. */
    @Transactional
    public StudentPetResponse incubateEgg(String tenantId, String userId, String eggId) {
        String studentId = requireStudent(tenantId, userId);
        requireOpen(tenantId);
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

    /** Hatches a full egg: its PET is kept under the egg's id, on screen while fewer than two are. */
    @Transactional
    public StudentPetResponse openEgg(String tenantId, String userId, String eggId, String name) {
        String studentId = requireStudent(tenantId, userId);
        requireOpen(tenantId);
        String trimmed = petName(name);
        MapSqlParameterSource key = key(tenantId, studentId).addValue("id", eggId);
        // The PET row before the egg, as append and pour lock them: the other order deadlocks with a hand-in.
        jdbc.queryForList("select 1 " + ROW + " for update", key);
        String hatched = jdbc.query("select * " + EGG + " and id = :id for update", key, rs -> {
            if (!rs.next()) throw new ResourceNotFoundException("The egg was not found.");
            if (rs.getInt("warmth") < rs.getInt("need")) throw new ConflictException("The egg is not ready to hatch.");
            return PetEggs.hatch(new Egg(rs.getString("element"), rs.getString("rarity"), rs.getString("species")));
        });
        kept.add(key, eggId, hatched, trimmed);
        collect(key, hatched);
        jdbc.update("delete " + EGG + " and id = :id", key);
        pour(key, 0);
        return read(tenantId, studentId);
    }

    /** The oldest kept PET becomes the companion: the swap of a client from before every PET was kept. */
    @Transactional
    public StudentPetResponse swap(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        List<KeptPetResponse> others = kept.list(key(tenantId, studentId));
        if (others.isEmpty()) throw new ConflictException("There are not two PETs to swap.");
        return raise(tenantId, studentId, others.getFirst().id());
    }

    /** Makes this kept PET the companion, on screen; the companion before it is kept as it is. It is not owed the days it was kept. */
    @Transactional
    public StudentPetResponse raisePet(String tenantId, String userId, String petId) {
        return raise(tenantId, requireStudent(tenantId, userId), petId);
    }

    private StudentPetResponse raise(String tenantId, String studentId, String petId) {
        requireOpen(tenantId);
        append(tenantId, studentId, Season.at(clock.instant()));
        kept.raise(key(tenantId, studentId), petId, LocalDate.now(clock.withZone(LeaderboardXp.ZONE)).minusDays(1));
        return read(tenantId, studentId);
    }

    /** Puts a PET on screen or takes it off, {@code petId} null for the companion; at most {@link PetEngine#PETS_SHOWN} are on screen. */
    @Transactional
    public StudentPetResponse show(String tenantId, String userId, String petId, boolean shown) {
        String studentId = requireStudent(tenantId, userId);
        requireOpen(tenantId);
        kept.show(key(tenantId, studentId), petId, shown);
        return read(tenantId, studentId);
    }

    /**
     * One seed: +25 fullness (only when not full), no growth; it ends a run of hungry days. The ended days are settled first, like
     * food from the shop: on a page left open overnight the seed would fill the PET and the next read take yesterday's hunger.
     */
    @Transactional
    public StudentPetResponse feed(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        refresh(tenantId, studentId, Season.at(clock.instant()));
        MapSqlParameterSource key = key(tenantId, studentId);
        Instant now = clock.instant();
        int[] pet = jdbc.query("select fullness, seeds " + ROW + " and hatched_at is not null for update", key,
                rs -> rs.next() ? new int[] {rs.getInt(1), rs.getInt(2)} : null);
        if (pet == null) throw new ConflictException("The PET is not hatched yet.");
        requireOpen(tenantId);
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

    /** While an admin has paused the PET, a tab left open must not play on: every action is refused, only reads go through. */
    void requireOpen(String tenantId) {
        if (seasons.pausedNow(tenantId, RankSeasons.PET)) throw new ConflictException("The PET is paused.");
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
                    rs.getString("egg_element"), rs.getString("egg_rarity"), List.of(), null, null, 0, rs.getInt("answer_bank"), List.of(),
                    rs.getBoolean("shown"), List.of());
        });
        if (pet == null) {
            return new StudentPetResponse(0, false, null, null, null, 0, 1, 0, PetEngine.STAGE_FROM.get(1), 0, 0, 0, false, null, List.of(), 0,
                    List.of(), 0, null, PetEngine.STARTER_NEED, true, seasons.pausedNow(tenantId, RankSeasons.PET), null, null, List.of(), null,
                    weeklyElement, weeklyDaysLeft, 0, List.of(), true, List.of());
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
        List<PetEggResponse> eggs = jdbc.query("select * " + EGG + " order by created_at, id", key, (rs, n) -> PetEggs.shown(rs));
        List<KeptPetResponse> others = kept.list(key);
        RestingPetResponse resting = others.stream().findFirst()
                .map(k -> new RestingPetResponse(k.species(), k.name(), k.growth(), k.stage())).orElse(null);
        return new StudentPetResponse(pet.warmth(), pet.hatched(), pet.hatchedAt(), pet.species(), pet.name(), pet.growth(), pet.stage(),
                pet.stageFrom(), pet.nextStageAt(), pet.bonusPct(), pet.seeds(), pet.fullness(), pet.sad(), stats, recent, streak, streakDays,
                pet.hungryDays(), pet.leftPet(), pet.hatchWarmth(), pet.firstPick(),
                seasons.pausedNow(tenantId, RankSeasons.PET), pet.eggElement(), pet.eggRarity(), eggs, resting, weeklyElement, weeklyDaysLeft,
                pet.answerBank(), jdbc.queryForList("select species from student_pet_species where tenant_id = :t and student_id = :s "
                        + "order by first_at, species", key, String.class), pet.shown(), others);
    }

    private Set<LocalDate> openDays(MapSqlParameterSource key, LocalDate from, LocalDate to, boolean dueOnly) {
        return new HashSet<>(jdbc.queryForList(OPEN_DAYS, new MapSqlParameterSource(key.getValues()).addValue("from", from).addValue("to", to)
                .addValue("zone", LeaderboardXp.ZONE.getId()).addValue("states", LmsStatePolicy.completedAttemptStates())
                .addValue("dueOnly", dueOnly), LocalDate.class));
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
        Event event = Event.submit(assignmentId, at, score10, rs.getBoolean("late"),
                opened != null && at.isBefore(opened.plus(PetEngine.EARLY_WITHIN)), StudentRankService.correct(rs, score10));
        return wasted(StudentRankService.event(rs)) ? event.cold() : event;
    }

    /** Work the rank pays 0 XP for (more than half wrong, or rushed) does not warm an egg either (owner 27/12/2026). */
    private static boolean wasted(RankEngine.Event event) {
        return !event.at().isBefore(PetEngine.SHARED_CAP_START) && RankTopicXp.earnsNothing(event);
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
