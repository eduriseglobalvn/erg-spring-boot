package com.erg.ergspringboot.elearning.internal.engagement;

import static com.erg.ergspringboot.elearning.internal.engagement.RankModuleBudget.tag;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Change;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Move;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Placement;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the student rank (V213). The ledger is final: a recompute appends, with {@link RankEngine} from the stored state, only
 * the facts in the LMS tables (first graded hand-ins, missed deadlines, full-mark training redos) from
 * {@link RankEngine#RANK_START} on that are not in the ledger yet, with stable ids. Later
 * LMS changes (an archived assignment, a new due date, a class move) never rewrite written LP. So the submit and grade hooks,
 * the MISSED sweep and the deploy replay are the same call, and repeating it changes nothing.
 */
@Service
public class StudentRankService {

    static final String ROW ="from student_rank where tenant_id = :t and student_id = :s and season_key = :k";
    private final NamedParameterJdbcTemplate jdbc;
    private final StudentPetService pets;
    private final RankSeasons seasons;
    private final RankModuleBudget budget;
    private final RankTopicGames topicGames;

    public StudentRankService(JdbcTemplate jdbc, StudentPetService pets, RankSeasons seasons) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.budget = new RankModuleBudget(this.jdbc);
        this.topicGames = new RankTopicGames(this.jdbc);
        this.seasons = seasons;
        this.pets = pets;
    }

    /**
     * Appends the student's unwritten facts of the season containing {@code at}; serialized per student by the row lock. The PET
     * goes first, so each new SUBMIT finds its LP bonus in the PET ledger.
     */
    @Transactional
    public void recompute(String tenantId, String studentId, Instant at) {
        pets.append(tenantId, studentId, Season.at(at));
        append(tenantId, studentId, seasons.at(tenantId, at), true);
    }

    private void append(String tenantId, String studentId, Season season, boolean catchUpPrevious) {
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", studentId).addValue("k", season.key());
        MapSqlParameterSource previousKey = new MapSqlParameterSource(key.getValues()).addValue("k", season.previous().key());
        boolean exists = !jdbc.queryForList("select 1 " + ROW, key).isEmpty();
        // The soft reset is final too, so the previous season's unwritten facts go in before it is computed.
        if (!exists && catchUpPrevious && !jdbc.queryForList("select 1 " + ROW, previousKey).isEmpty()) {
            append(tenantId, studentId, season.previous(), false);
        }
        State previous = exists ? null : jdbc.query("select tier_key, division, lp " + ROW, previousKey,
                rs -> rs.next() ? State.of(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3)) : null);
        boolean created = jdbc.update("insert into student_rank (tenant_id, student_id, season_key) values (:t, :s, :k) on conflict do nothing",
                key) == 1;
        // An admin reset (BUG-100) keeps the tier for the placement games; a school year without one drops a tier.
        boolean placing = created && season.placement() && previous != null && previous.tier() != null;
        Placement[] placement = {placing ? new Placement(RankEngine.PLACEMENT_GAMES, 0) : Placement.NONE};
        State start = created ? RankEngine.seasonStart(previous, placing) : jdbc.query(
                "select tier_key, division, lp, in_series, series_wins, series_losses, shield_remaining, placement_left, placement_wins "
                        + ROW + " for update", key,
                rs -> {
                    rs.next();
                    placement[0] = new Placement(rs.getInt(8), rs.getInt(9));
                    return new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3), rs.getBoolean(4), rs.getInt(5),
                            rs.getInt(6), rs.getInt(7));
                });

        Set<String> written = new HashSet<>(jdbc.query("select assignment_id || '|' || kind || coalesce('|' || attempt_id, '') "
                + "from student_rank_lp_change where tenant_id = :t and student_id = :s and season_key = :k and assignment_id is not null",
                key, (rs, n) -> rs.getString(1)));
        Set<String> missed = written.stream().filter(w -> w.endsWith("|MISSED")).map(w -> w.substring(0, w.indexOf('|'))).collect(Collectors.toSet());
        // A MISSED after the SUBMIT was written is late news about a counted assignment: skip it (pending() does the same).
        Map<String, String> work = new java.util.HashMap<>();
        List<Event> facts = events(tenantId, studentId, season, work);
        List<Event> events = facts.stream().filter(e -> !written.contains(factKey(e))
                && ("REDO".equals(e.kind()) || !written.contains(e.assignmentId() + "|SUBMIT"))).toList();
        if (!created && events.isEmpty()) return;
        Map<LocalDate, Integer> practiced = new java.util.HashMap<>();
        jdbc.query("""
                select cast(at at time zone 'Asia/Ho_Chi_Minh' as date), sum(delta) from student_rank_lp_change
                where tenant_id = :t and student_id = :s and season_key = :k and kind = 'PRACTICE' group by 1
                """, key, rs -> {
            practiced.put(rs.getObject(1, LocalDate.class), rs.getInt(2));
        });
        Result result = RankEngine.run(start, placement[0], seasons.boosts(tenantId, RankSeasons.XP), missed, practiced, events, RankEngine.PracticeGames.ON,
                Set.of(), paid(key, work).withGames(topicGames.of(tenantId, studentId, start.tier(), facts, work)));

        List<SqlParameterSource> changeRows = new ArrayList<>();
        List<SqlParameterSource> moveRows = new ArrayList<>();
        Instant seasonStart = season.start().toInstant();
        if (created && previous != null && previous.tier() != null) {
            String id = id(tenantId, studentId, season.key(), null, "SEASON_RESET");
            // Never a silent change (owner, 14/12/2026): the reset row takes away the XP the student had, and a tier drop has its move.
            int lost = -Math.max(0, previous.lp());
            changeRows.add(changeRow(key, id, null, "SEASON_RESET", lost, "SEASON_RESET:" + lost, 0, start.tier(), start.division(), seasonStart));
            if (RankEngine.position(previous.tier(), previous.division()) != RankEngine.position(start.tier(), start.division())) {
                moveRows.add(moveRow(key, id(id, "move"), "DEMOTED", previous.tier(), previous.division(), start.tier(), start.division(), seasonStart));
            }
        }
        List<String> changeIds = new ArrayList<>();
        for (Change change : result.changes()) {
            String id = change.attemptId() == null ? id(tenantId, studentId, season.key(), change.assignmentId(), change.kind())
                    : id(tenantId, studentId, season.key(), change.assignmentId(), change.kind(), change.attemptId());
            changeIds.add(id);
            changeRows.add(changeRow(key, id, change.assignmentId(), change.kind(), change.delta(), RankEngine.reasonsText(change.reasons()),
                    change.lpAfter(), change.tier(), change.division(), change.at()).addValue("attempt", change.attemptId())
                    .addValue("fromTier", change.fromTier()).addValue("run", change.run() == 0 ? null : change.run())
                    .addValue("correct", change.correct()).addValue("total", change.total()));
        }
        for (Move move : result.moves()) {
            moveRows.add(moveRow(key, id(changeIds.get(move.changeIndex()), "move"), move.kind(), move.fromKey(), move.fromDivision(),
                    move.toKey(), move.toDivision(), move.at()));
        }
        jdbc.batchUpdate(INSERT_CHANGE, changeRows.toArray(SqlParameterSource[]::new));
        jdbc.batchUpdate(INSERT_MOVE, moveRows.toArray(SqlParameterSource[]::new));
        saveState(key, result.state(), result.placement());
        settle(key, created ? start : null, result, seasonStart);
    }

    /** Opens the frames of the tiers reached; any change of tier drops the manual frame choice, so the frame follows the rank. */
    void settle(MapSqlParameterSource key, State start, Result result, Instant seasonStart) {
        unlockFrames(key, start, result, seasonStart);
        if (start != null || result.moves().stream().anyMatch(m -> !m.toKey().equals(m.fromKey()))) {
            jdbc.update("delete from student_frame_choice where tenant_id = :t and student_id = :s", key);
        }
    }

    /** Redos from here on that the old rule (beat the all-time best) paid 0 are made up once (owner 18/12/2026). */
    static final Instant REDO_BACKFILL_FROM = LocalDate.of(2026, 12, 1).atStartOfDay(LeaderboardXp.ZONE).toInstant();

    /**
     * Pays once, as one REDO_BACKFILL row, the redos between REDO_BACKFILL_FROM and REDO_DAILY_START that the daily rule would
     * have counted (first of the day, or beating the day's best) but the old rule paid 0. Adds only. Returns the XP added.
     */
    @Transactional
    public int backfillRedos(String tenantId, String studentId, Season season) {
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", studentId).addValue("k", season.key());
        String id = id(tenantId, studentId, season.key(), null, "REDO_BACKFILL");
        if (!jdbc.queryForList("select 1 from student_rank_lp_change where id = :id", Map.of("id", id)).isEmpty()) return 0;
        Placement[] placement = {Placement.NONE};
        State state = jdbc.query("select tier_key, division, lp, in_series, series_wins, series_losses, shield_remaining, placement_left, "
                + "placement_wins " + ROW + " for update", key, rs -> {
                    if (!rs.next()) return null;
                    placement[0] = new Placement(rs.getInt(8), rs.getInt(9));
                    return new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3), rs.getBoolean(4), rs.getInt(5),
                            rs.getInt(6), rs.getInt(7));
                });
        if (state == null || state.tier() == null) return 0;
        OffsetDateTime from = season.countedFrom().toOffsetDateTime();
        OffsetDateTime to = season.end().toOffsetDateTime();
        Set<String> paid = new HashSet<>();
        jdbc.query(RankFacts.of(RankFacts.REDOS, studentId), factParams(tenantId, studentId, from, to), rs -> {
            if (rs.getBoolean("better")) paid.add(rs.getString("attempt_id"));
        });
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.RANK);
        List<Event> owed = new ArrayList<>();
        jdbc.query(RankFacts.of(RankFacts.REDOS, studentId), factParams(tenantId, studentId, from, to)
                .addValue("redoDailyStart", OffsetDateTime.ofInstant(REDO_BACKFILL_FROM, LeaderboardXp.ZONE))
                .addValue("rulesStart", OffsetDateTime.ofInstant(REDO_BACKFILL_FROM, LeaderboardXp.ZONE)), rs -> {
            Event event = event(rs).asRetry(rs.getString("attempt_id"), rs.getInt("run"), rs.getBoolean("better"));
            if (event.better() && !paid.contains(event.attemptId()) && !event.at().isBefore(REDO_BACKFILL_FROM)
                    && event.at().isBefore(RankEngine.REDO_DAILY_START) && !RankSeasons.paused(pauses, event.at())) {
                owed.add(event);
            }
        });
        Set<String> missed = new HashSet<>(jdbc.queryForList("select assignment_id from student_rank_lp_change "
                + "where tenant_id = :t and student_id = :s and season_key = :k and kind = 'MISSED'", key, String.class));
        int total = owed.stream().mapToInt(e -> RankEngine.redoXp(state, e, missed.contains(e.assignmentId()))).sum();
        if (total <= 0) return 0;
        Instant now = Instant.now();
        State after = RankEngine.move(state, total, false, false, now);
        jdbc.update(INSERT_CHANGE, changeRow(key, id, null, "REDO_BACKFILL", total, "REDO_BACKFILL:" + total, after.lp(), after.tier(),
                after.division(), now).addValue("run", owed.size()));
        if (RankEngine.position(state.tier(), state.division()) != RankEngine.position(after.tier(), after.division())) {
            jdbc.update(INSERT_MOVE, moveRow(key, id(id, "move"), "PROMOTED", state.tier(), state.division(), after.tier(),
                    after.division(), now));
        }
        saveState(key, after, placement[0]);
        return total;
    }

    /**
     * Gives back, once per hand-in as its own RUSHED_REFUND row, the RUSHED penalty of the season's hand-ins that rank v4 does not
     * call rushed (owner, 22/12/2026, #304). Adds only. Returns the XP added.
     */
    @Transactional
    public int refundRushed(String tenantId, String studentId, Season season) {
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", studentId).addValue("k", season.key());
        Placement[] placement = {Placement.NONE};
        State state = jdbc.query("select tier_key, division, lp, in_series, series_wins, series_losses, shield_remaining, placement_left, "
                + "placement_wins " + ROW + " for update", key, rs -> {
                    if (!rs.next()) return null;
                    placement[0] = new Placement(rs.getInt(8), rs.getInt(9));
                    return new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3), rs.getBoolean(4), rs.getInt(5),
                            rs.getInt(6), rs.getInt(7));
                });
        if (state == null || state.tier() == null) return 0;
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select c.id, c.assignment_id, c.kind, c.attempt_id, c.reasons, c.run_no, c.from_tier, c.at from student_rank_lp_change c
                where c.tenant_id = :t and c.student_id = :s and c.season_key = :k and c.reasons like '%RUSHED:%'
                  and c.kind in ('SUBMIT', 'REDO') and c.at < cast(:v4 as timestamptz)
                  and not exists (select 1 from student_rank_lp_change r where r.tenant_id = :t and r.student_id = :s and r.season_key = :k
                                  and r.kind = 'RUSHED_REFUND' and r.assignment_id = c.assignment_id
                                  and r.attempt_id is not distinct from c.attempt_id)
                order by c.at, c.id
                """, new MapSqlParameterSource(key.getValues()).addValue("v4", OffsetDateTime.ofInstant(RankEngine.V4_START, LeaderboardXp.ZONE)));
        if (rows.isEmpty()) return 0;
        Map<String, Event> facts = new java.util.HashMap<>();
        for (Event event : events(tenantId, studentId, season)) facts.put(factKey(event), event);
        int added = 0;
        Instant now = Instant.now();
        for (Map<String, Object> row : rows) {
            String assignmentId = (String) row.get("assignment_id");
            String attemptId = (String) row.get("attempt_id");
            Event event = facts.get(assignmentId + "|" + row.get("kind") + (attemptId == null ? "" : "|" + attemptId));
            if (event == null || event.score10() < RankEngine.RUSHED_BELOW && RankEngine.tooFast(event.taken(), event.total())) continue;
            int xp = RankTopicXp.rushedCost(RankEngine.parseReasons((String) row.get("reasons")), event.at(), (Integer) row.get("run_no"),
                    (String) row.get("from_tier"));
            if (xp <= 0) continue;
            State after = RankEngine.move(state, xp, false, false, now);
            String id = id(tenantId, studentId, season.key(), assignmentId, "RUSHED_REFUND", attemptId);
            jdbc.update(INSERT_CHANGE, changeRow(key, id, assignmentId, "RUSHED_REFUND", xp, "RUSHED_REFUND:" + xp, after.lp(), after.tier(),
                    after.division(), now).addValue("attempt", attemptId));
            if (RankEngine.position(state.tier(), state.division()) != RankEngine.position(after.tier(), after.division())) {
                RankEngine.Move move = new RankEngine.Move("PROMOTED", state.tier(), state.division(), after.tier(), after.division(), now, 0);
                jdbc.update(INSERT_MOVE, moveRow(key, id(id, "move"), move.kind(), move.fromKey(), move.fromDivision(), move.toKey(),
                        move.toDivision(), now));
                settle(key, null, new Result(after, List.of(new Change(assignmentId, "RUSHED_REFUND", now, xp, List.of(), after.lp(), after.tier(),
                        after.division(), attemptId, state.tier(), 0, null, null)), List.of(move), Set.of(after.tier()), placement[0]), now);
            }
            state = after;
            added += xp;
        }
        saveState(key, state, placement[0]);
        return added;
    }

    static final String INSERT_CHANGE = """
            insert into student_rank_lp_change (id, tenant_id, student_id, season_key, assignment_id, kind, delta, reasons, lp_after,
                tier_key, division, at, attempt_id, from_tier, run_no, correct_count, question_count)
            values (:id, :t, :s, :k, :assignment, :kind, :delta, :reasons, :lp, :tier, :division, cast(:at as timestamptz),
                cast(:attempt as varchar), cast(:fromTier as varchar), cast(:run as integer), cast(:correct as integer), cast(:total as integer))
            """;
    static final String INSERT_MOVE = """
            insert into student_rank_move (id, tenant_id, student_id, season_key, kind, from_key, from_division, to_key, to_division, at)
            values (:id, :t, :s, :k, :kind, :fromKey, :fromDivision, :toKey, :toDivision, cast(:at as timestamptz))
            """;

    void saveState(MapSqlParameterSource key, State state, Placement placement) {
        jdbc.update("""
                update student_rank set tier_key = :tier, division = :division, lp = :lp, in_series = :series,
                    series_wins = :wins, series_losses = :losses, shield_remaining = :shield, placement_left = :placementLeft,
                    placement_wins = :placementWins, updated_at = now()
                where tenant_id = :t and student_id = :s and season_key = :k
                """, new MapSqlParameterSource(key.getValues()).addValue("tier", state.tier()).addValue("division", state.division())
                .addValue("lp", state.lp()).addValue("series", state.series()).addValue("wins", state.seriesWins())
                .addValue("losses", state.seriesLosses()).addValue("shield", state.shield())
                .addValue("placementLeft", placement.left()).addValue("placementWins", placement.wins()));
    }

    /**
     * The tenant's students with facts in the last {@code days} of {@code season} not in the ledger yet, plus season roll-overs.
     * Earlier seasons need no sweep: their unwritten facts are appended before the soft reset (see append).
     */
    List<String> pending(String tenantId, Season season, Instant now, int days) {
        Instant from = season.countedFrom().toInstant().isAfter(now.minus(java.time.Duration.ofDays(days)))
                ? season.countedFrom().toInstant() : now.minus(java.time.Duration.ofDays(days));
        // coalesce(assignment_id, ''): the expression of uq_student_rank_lp_change_fact, else each fact reads the student's whole ledger
        return jdbc.queryForList("""
                select distinct f.student_id from (""" + RankFacts.of(RankFacts.FACTS, null) + """
                ) f
                where """ + notPaused("f") + """
                  and not exists (select 1 from student_rank_lp_change c
                                  where c.tenant_id = f.tenant_id and c.student_id = f.student_id and c.season_key = :k
                                    and coalesce(c.assignment_id, '') = f.assignment_id and c.kind in (f.kind, 'SUBMIT'))
                union
                select r.student_id from (""" + RankFacts.redosOfRecent() + """
                ) r
                where """ + notPaused("r") + """
                  and not exists (select 1 from student_rank_lp_change c
                                  where c.tenant_id = r.tenant_id and c.student_id = r.student_id and c.season_key = :k
                                    and coalesce(c.assignment_id, '') = r.assignment_id and c.kind = 'REDO'
                                    and coalesce(c.attempt_id, '') = r.attempt_id)
                union
                select x.student_id from (""" + RankFacts.practicesOfRecent() + """
                ) x
                where """ + notPaused("x") + """
                  and not exists (select 1 from student_rank_lp_change c
                                  where c.tenant_id = x.tenant_id and c.student_id = x.student_id and c.season_key = :k
                                    and coalesce(c.assignment_id, '') = x.assignment_id and c.kind = 'PRACTICE')
                union
                select p.student_id from student_rank p
                where p.tenant_id = :tenantId and p.season_key = :prev and p.tier_key is not null
                  and not exists (select 1 from student_rank c where c.tenant_id = p.tenant_id and c.student_id = p.student_id and c.season_key = :k)
                """, factParams(tenantId, null, OffsetDateTime.ofInstant(from, LeaderboardXp.ZONE), season.end().toOffsetDateTime())
                .addValue("k", season.key()).addValue("prev", season.previous().key()), String.class);
    }

    /** A fact of {@code alias} outside every RANK pause: paused facts are never written, so the sweep must not list them each run. */
    private static String notPaused(String alias) {
        // leading space: a text block drops the trailing blank after "where"
        return " not exists (select 1 from engagement_pause pz where pz.tenant_id = " + alias + ".tenant_id and pz.scope = 'RANK' and "
                + alias + ".at >= pz.starts_at and (pz.ends_at is null or " + alias + ".at < pz.ends_at))";
    }

    /** Every student of the tenant with a fact in {@code season} or a ranked row in the previous one: the replay set. */
    List<String> studentsOf(String tenantId, Season season) {
        return jdbc.queryForList("""
                select distinct f.student_id from (""" + RankFacts.of(RankFacts.FACTS, null) + """
                ) f
                union
                select x.student_id from (""" + RankFacts.of(RankFacts.PRACTICES, null) + """
                ) x
                union
                select student_id from student_rank where tenant_id = :tenantId and season_key = :prev and tier_key is not null
                """, factParams(tenantId, null, season.countedFrom().toOffsetDateTime(), season.end().toOffsetDateTime())
                .addValue("prev", season.previous().key()), String.class);
    }

    /** Tenants that have students: the sweep runs per tenant so its windows use the tenant-leading indexes. */
    List<String> tenants() {
        return jdbc.queryForList("select distinct tenant_id from lms_students where tenant_id is not null", Map.of(), String.class);
    }

    /** Tenants that have students and no replay marker {@code name} yet. */
    List<String> tenantsWithoutReplay(String name) {
        return jdbc.queryForList("""
                select distinct s.tenant_id from lms_students s
                where s.tenant_id is not null
                  and not exists (select 1 from student_rank_replay r where r.tenant_id = s.tenant_id and r.name = :name)
                """, Map.of("name", name), String.class);
    }

    // The pool runs with auto-commit off: without a transaction the marker is rolled back and every sweep replays all students.
    @Transactional
    public void markReplayed(String tenantId, String name, Season season, int students) {
        jdbc.update("""
                insert into student_rank_replay (tenant_id, name, season_key, students) values (:t, :name, :k, :n)
                on conflict (tenant_id, name) do update set season_key = excluded.season_key, students = excluded.students, finished_at = now()
                """, new MapSqlParameterSource("t", tenantId).addValue("name", name).addValue("k", season.key()).addValue("n", students));
    }

    /** What the ledger paid so far, for rank v4 (see {@link RankTopicXp.Paid}). */
    private RankTopicXp.Paid paid(MapSqlParameterSource key, Map<String, String> work) {
        RankTopicXp.Paid paid = new RankTopicXp.Paid(work, new java.util.HashMap<>(), new HashSet<>(), new HashSet<>());
        jdbc.query("""
                select assignment_id, kind, delta, reasons, at from student_rank_lp_change
                where tenant_id = :t and student_id = :s and season_key = :k and assignment_id is not null
                  and (kind = 'PRACTICE' or reasons like '%BONUS_90:%')
                """, key, rs -> {
            List<RankEngine.Reason> reasons = RankEngine.parseReasons(rs.getString("reasons"));
            String id = rs.getString("assignment_id");
            if (!"PRACTICE".equals(rs.getString("kind"))) {
                paid.bonus().add(id);
                return;
            }
            Instant at = rs.getObject("at", OffsetDateTime.class).toInstant();
            int event = reasons.stream().filter(r -> "EVENT_BONUS".equals(r.reason())).mapToInt(RankEngine.Reason::delta).sum();
            paid.paid().merge(paid.weekKey(id, at), rs.getInt("delta") - event, Integer::sum);
            if (reasons.stream().anyMatch(r -> "PRACTICE".equals(r.reason()))) paid.gameDays().add(at.atZone(LeaderboardXp.ZONE).toLocalDate());
        });
        return paid;
    }

    List<Event> events(String tenantId, String studentId, Season season) {
        return events(tenantId, studentId, season, new java.util.HashMap<>());
    }

    /** {@code work} is filled with the quiz and part of each self-study attempt. */
    private List<Event> events(String tenantId, String studentId, Season season, Map<String, String> work) {
        Map<String, Integer> bonus = new java.util.HashMap<>();
        jdbc.query("""
                select assignment_id, bonus_pct from student_pet_ledger
                where tenant_id = :t and student_id = :s and kind = 'SUBMIT' and bonus_pct > 0
                """, Map.of("t", tenantId, "s", studentId), rs -> {
            bonus.put(rs.getString(1), rs.getInt(2));
        });
        MapSqlParameterSource params = factParams(tenantId, studentId, season.countedFrom().toOffsetDateTime(), season.end().toOffsetDateTime());
        // The quiz and best-before ratio of each event, to price it by its topic (#269) once the quizzes are known.
        Map<Event, Object[]> topics = new java.util.IdentityHashMap<>();
        List<Event> events = new ArrayList<>(jdbc.query(RankFacts.of(RankFacts.FACTS, studentId), params, (rs, n) ->
                tag(topics, rs, event(rs).withBonus(bonus.getOrDefault(rs.getString("assignment_id"), 0)), 0)));
        events.addAll(jdbc.query(RankFacts.of(RankFacts.REDOS, studentId), params, (rs, n) -> tag(topics, rs,
                event(rs).asRetry(rs.getString("attempt_id"), rs.getInt("run"), rs.getBoolean("better")), rs.getDouble("paid_before"))));
        events.addAll(jdbc.query(RankFacts.of(RankFacts.PRACTICES, studentId), params, (rs, n) -> {
            work.put(rs.getString("assignment_id"), rs.getString("quiz_id") + "|" + rs.getInt("part"));
            return tag(topics, rs, practiceEvent(rs), rs.getDouble("best_before"));
        }));
        budget.price(tenantId, events, topics);
        // An admin pause (exam weeks): nothing in it counts, now or after it ends; a MISSED counts by its deadline, 15 minutes before.
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.RANK);
        events.removeIf(e -> RankSeasons.paused(pauses, e.at())
                || "MISSED".equals(e.kind()) && RankSeasons.paused(pauses, e.at().minus(java.time.Duration.ofMinutes(15))));
        return events;
    }

    static Event practiceEvent(ResultSet rs) throws SQLException {
            Instant at = rs.getObject("at", OffsetDateTime.class).toInstant();
            OffsetDateTime started = rs.getObject("started_at", OffsetDateTime.class);
            int questions = rs.getInt("total_questions");
            int total = questions > 0 ? questions : rs.getInt("answer_count");
            return Event.practice(rs.getString("assignment_id"), at, StudentPetService.practiceCorrect(rs), total,
                    started == null ? null : java.time.Duration.between(started.toInstant(), at),
                    // Before V2_START a run counted per day.
                    at.isBefore(RankEngine.V2_START) ? rs.getBoolean("retry") ? 2 : 1 : rs.getInt("run"), rs.getBoolean("better"));
    }

    /** What identifies a fact in the ledger: assignment and kind, plus the attempt of a retry. */
    static String factKey(Event event) {
        return event.assignmentId() + "|" + event.kind() + (event.attemptId() == null ? "" : "|" + event.attemptId());
    }

    static Event event(ResultSet rs) throws SQLException {
        String assignmentId = rs.getString("assignment_id");
        Instant at = rs.getObject("at", OffsetDateTime.class).toInstant();
        if ("MISSED".equals(rs.getString("kind"))) return Event.missed(assignmentId, at);
        OffsetDateTime started = rs.getObject("started_at", OffsetDateTime.class);
        Number limit = (Number) rs.getObject("max_duration_minutes");
        Number questions = (Number) rs.getObject("total_questions");
        Integer limitMinutes = limit == null ? null : limit.intValue();
        Integer questionCount = questions == null ? null : questions.intValue();
        Instant startedAt = started == null ? null : started.toInstant();
        double score10 = score10(number(rs, "score"), number(rs, "max_score"), number(rs, "percent"));
        long answers = rs.getLong("answer_count");
        int total = questionCount != null && questionCount > 0 ? questionCount : (int) answers;
        // Correct / total questions, but never below the score ratio: a hand-graded or partly right answer has no "correct"
        // flag and would otherwise count as wrong. Without graded answers the score ratio stands alone.
        double accuracy = answers > 0 && total > 0 ? Math.min(1, Math.max((double) rs.getLong("correct_count") / total, score10 / 10))
                : score10 / 10;
        java.time.Duration taken = startedAt == null ? null : java.time.Duration.between(startedAt, at);
        Event event = Event.submit(assignmentId, at, score10, accuracy, taken, RankEngine.expectedTime(limitMinutes, questionCount),
                rs.getBoolean("late"), at.isBefore(RankEngine.V4_START) ? RankEngine.rushedTime(startedAt, at, limitMinutes, questionCount)
                        : RankEngine.tooFast(taken, total));
        return answers > 0 && total > 0 ? event.withAnswers((int) rs.getLong("correct_count"), total) : event;
    }

    private static Double number(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        return value == null ? null : ((Number) value).doubleValue();
    }

    /** Score on a 10 scale: score / max, else the stored percent. Only final (graded) scores reach here. */
    static double score10(Double score, Double maxScore, Double percent) {
        double value = maxScore != null && maxScore > 0 && score != null ? score / maxScore * 10 : percent == null ? 0 : percent / 10;
        return Math.max(0, Math.min(10, value));
    }

    /**
     * Correct answers of a {@link RankFacts#FACTS} or {@link RankFacts#REDOS} hand-in; without graded answers the score ratio of the
     * question count stands in.
     */
    static int correct(ResultSet rs, double score10) throws SQLException {
        return correct(rs.getLong("answer_count"), rs.getLong("correct_count"), rs.getInt("total_questions"), score10);
    }
    static int correct(long rows, long right, int total, double score10) { return rows > 0 ? (int) right : (int) Math.floor(score10 / 10 * total + 1e-9); }

    static MapSqlParameterSource factParams(String tenantId, String studentId, OffsetDateTime from, OffsetDateTime to) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("studentId", studentId).addValue("from", from)
                .addValue("to", to).addValue("states", LmsStatePolicy.completedAttemptStates())
                .addValue("rankStart", OffsetDateTime.ofInstant(RankEngine.RANK_START, LeaderboardXp.ZONE))
                .addValue("rulesStart", OffsetDateTime.ofInstant(RankEngine.V2_START, LeaderboardXp.ZONE))
                .addValue("redoDailyStart", OffsetDateTime.ofInstant(RankEngine.REDO_DAILY_START, LeaderboardXp.ZONE))
                .addValue("v3Start", OffsetDateTime.ofInstant(RankEngine.V3_START, LeaderboardXp.ZONE))
                .addValue("v6Start", OffsetDateTime.ofInstant(RankTopicXp.V6_START, LeaderboardXp.ZONE))
                .addValue("penaltyStart", OffsetDateTime.ofInstant(RankEngine.PENALTY_START, LeaderboardXp.ZONE));
    }

    /**
     * A frame opens the first time its tier is reached (V140 student_frame, kept for good); {@code start} only for a new season row.
     */
    private void unlockFrames(MapSqlParameterSource key, State start, Result result, Instant seasonStart) {
        Map<String, Instant> firstReached = new LinkedHashMap<>();
        if (start != null) firstReached.put(start.tier(), seasonStart);
        for (Change change : result.changes()) {
            if (change.tier() != null) firstReached.putIfAbsent(change.tier(), change.at());
        }
        List<SqlParameterSource> rows = firstReached.entrySet().stream().map(entry -> {
            LocalDate day = entry.getValue().atZone(LeaderboardXp.ZONE).toLocalDate();
            return (SqlParameterSource) new MapSqlParameterSource(key.getValues()).addValue("tier", entry.getKey())
                    .addValue("day", day).addValue("year", StudentTierService.schoolYear(day));
        }).toList();
        jdbc.batchUpdate("""
                insert into student_frame (tenant_id, student_id, tier_key, unlocked_at, school_year) values (:t, :s, :tier, :day, :year)
                on conflict (tenant_id, student_id, tier_key) do nothing
                """, rows.toArray(SqlParameterSource[]::new));
    }

    static MapSqlParameterSource changeRow(MapSqlParameterSource key, String id, String assignmentId, String kind, int delta,
            String reasons, int lpAfter, String tier, Integer division, Instant at) {
        return new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("assignment", assignmentId).addValue("kind", kind)
                .addValue("attempt", null).addValue("fromTier", null).addValue("run", null).addValue("correct", null).addValue("total", null)
                .addValue("delta", delta).addValue("reasons", reasons).addValue("lp", lpAfter).addValue("tier", tier)
                .addValue("division", division).addValue("at", OffsetDateTime.ofInstant(at, LeaderboardXp.ZONE));
    }

    static SqlParameterSource moveRow(MapSqlParameterSource key, String id, String kind, String fromKey, Integer fromDivision,
            String toKey, Integer toDivision, Instant at) {
        return new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("kind", kind).addValue("fromKey", fromKey)
                .addValue("fromDivision", fromDivision).addValue("toKey", toKey).addValue("toDivision", toDivision)
                .addValue("at", OffsetDateTime.ofInstant(at, LeaderboardXp.ZONE));
    }

    /** Stable, so a repeated append can never write a fact twice and an acknowledged move keeps its id. */
    static String id(String... parts) {
        return UUID.nameUUIDFromBytes(String.join("|", java.util.Arrays.stream(parts).map(p -> p == null ? "" : p).toList())
                .getBytes(StandardCharsets.UTF_8)).toString();
    }
}
