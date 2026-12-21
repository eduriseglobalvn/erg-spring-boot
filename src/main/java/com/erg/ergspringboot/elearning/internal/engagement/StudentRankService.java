package com.erg.ergspringboot.elearning.internal.engagement;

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

    /**
     * Params tenantId, studentId (nullable = all), from, to, states. Kind SUBMIT: the first hand-in of each assignment, once
     * it no longer awaits a manual grade. MISSED: a deadline without any hand-in (needs_review included) by due + 15 minutes,
     * for a student assigned before the due time. Both windows are on indexed columns (V213).
     */
    static final String FACTS = """
            select a.tenant_id, a.student_id, a.assignment_id, 'SUBMIT' as kind, a.submitted_at as at, a.started_at, a.score,
                   a.max_score, a.percent, a.total_questions,
                   (asg.due_at is not null and a.submitted_at > asg.due_at
                       and not exists (select 1 from engagement_pause p where p.tenant_id = asg.tenant_id and p.scope = 'RANK'
                       and asg.due_at >= p.starts_at and (p.ends_at is null or asg.due_at < p.ends_at))) as late,
                   asg.max_duration_minutes, coalesce(asg.start_at, asg.created_at) as opened_at,
                   (select count(*) filter (where ans.correct) from attempt_answers ans
                    where ans.tenant_id = a.tenant_id and ans.attempt_id = a.id) as correct_count,
                   (select count(*) from attempt_answers ans where ans.tenant_id = a.tenant_id and ans.attempt_id = a.id) as answer_count,
                   asg.quiz_id
            from lms_attempts a
            join lms_assignments asg on asg.tenant_id = a.tenant_id and asg.id = a.assignment_id
            where a.tenant_id = :tenantId
              and (cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))
              and a.submitted_at >= cast(:from as timestamptz) and a.submitted_at < cast(:to as timestamptz)
              and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
              and lower(a.status) not in ('needs_review', 'review_required')
              and not exists (select 1 from lms_attempts e
                              where e.tenant_id = a.tenant_id and e.assignment_id = a.assignment_id and e.student_id = a.student_id
                                and e.submitted_at is not null and lower(e.status) in (:states) and coalesce(e.submitted_count, 0) > 0
                                and (e.submitted_at < a.submitted_at or (e.submitted_at = a.submitted_at and e.id < a.id)))

            union all

            select x.tenant_id, x.student_id, x.assignment_id, 'MISSED' as kind, x.missed_at as at, cast(null as timestamptz),
                   cast(null as double precision), cast(null as double precision), cast(null as double precision), cast(null as integer),
                   false, cast(null as integer), cast(null as timestamptz), cast(null as bigint), cast(null as bigint),
                   cast(null as varchar)
            from (
                with due as (
                    select asg.tenant_id, asg.id, asg.academic_class_id, asg.recipient_mode, asg.due_at,
                           asg.due_at + interval '15 minutes' as missed_at
                    from lms_assignments asg
                    where asg.tenant_id = :tenantId and asg.due_at is not null
                      and lower(asg.status) in ('assigned', 'active', 'published')
                      and asg.due_at >= cast(:from as timestamptz) - interval '15 minutes'
                      -- RankEngine drops a MISSED before PENALTY_START; filtered here too so pending() does not list it every sweep
                      and asg.due_at + interval '15 minutes' >= cast(:penaltyStart as timestamptz)
                      and asg.due_at < least(cast(:to as timestamptz), now()) - interval '15 minutes'
                )
                select d.tenant_id, d.id as assignment_id, d.due_at, d.missed_at, r.student_id, r.created_at as assigned_at
                from due d
                join assignment_recipients r on r.tenant_id = d.tenant_id and r.assignment_id = d.id
                where cast(:studentId as varchar) is null or r.student_id = cast(:studentId as varchar)
                union all
                select d.tenant_id, d.id, d.due_at, d.missed_at, s.id,
                       coalesce((select max(e.created_at) from lms_student_enrollments e
                                 where e.tenant_id = d.tenant_id and e.student_id = s.id and e.class_id = d.academic_class_id
                                   and upper(e.status) = 'ENROLLED'), s.created_at)
                from due d
                join lms_students s on s.tenant_id = d.tenant_id and s.academic_class_id = d.academic_class_id
                where lower(coalesce(d.recipient_mode, 'class')) = 'class'
                  and (cast(:studentId as varchar) is null or s.id = cast(:studentId as varchar))
                  and not exists (select 1 from assignment_recipients r where r.tenant_id = d.tenant_id and r.assignment_id = d.id)
            ) x
            join lms_students s on s.tenant_id = x.tenant_id and s.id = x.student_id
            where (s.status is null or lower(s.status) in ('active', 'enrolled')) and x.assigned_at < x.due_at
              and not exists (select 1 from lms_attempts a
                              where a.tenant_id = x.tenant_id and a.assignment_id = x.assignment_id and a.student_id = x.student_id
                                and a.submitted_at is not null and a.submitted_at < x.missed_at
                                and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0)
            """;

    /**
     * Same params as {@link #FACTS} plus rankStart, with FACTS' SUBMIT columns plus attempt_id. Kind REDO (owner, 10/12/2026):
     * per student and training assignment first handed in from rankStart on, every later graded hand-in; {@code better}: it beats the
     * best score of the hand-ins before it, or (from redoDailyStart, owner 18/12/2026, like self-study) it is the first hand-in of its
     * VN day or beats that day's best. One that does not earns nothing, so a mastered assignment cannot be farmed within a day; from
     * rulesStart on it is still listed, for a 0 XP row that tells the student why. {@code improved}: beats the all-time best (coins).
     */
    static final String REDOS = """
            select h.tenant_id, h.student_id, h.assignment_id, h.id as attempt_id, 'REDO' as kind, h.at, h.started_at, h.score,
                   h.n as run, h.ratio > h.best_before as improved,
                   (h.ratio > h.best_before or (h.at >= cast(:redoDailyStart as timestamptz)
                       and h.at < cast(:v3Start as timestamptz)
                       and (h.day_best_before is null or h.ratio > h.day_best_before))) as better, h.best_before, h.quiz_id,
                   h.max_score, h.percent, h.total_questions, (h.due_at is not null and h.at > h.due_at
                       and not exists (select 1 from engagement_pause p where p.tenant_id = h.tenant_id and p.scope = 'RANK'
                       and h.due_at >= p.starts_at and (p.ends_at is null or h.due_at < p.ends_at))) as late, h.max_duration_minutes,
                   (select count(*) filter (where ans.correct) from attempt_answers ans
                    where ans.tenant_id = h.tenant_id and ans.attempt_id = h.id) as correct_count,
                   (select count(*) from attempt_answers ans where ans.tenant_id = h.tenant_id and ans.attempt_id = h.id) as answer_count
            from (
                select a.tenant_id, a.student_id, a.assignment_id, a.id, a.submitted_at as at, a.started_at, a.score, a.max_score,
                       a.percent, a.total_questions, asg.due_at, asg.max_duration_minutes, lower(a.status) as status, asg.quiz_id,
                       row_number() over w as n,
                       first_value(lower(a.status)) over w as first_status,
                       case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end as ratio,
                       max(case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end)
                           over (w rows between unbounded preceding and 1 preceding) as best_before,
                       max(case when a.max_score > 0 then coalesce(a.score, 0) / a.max_score else coalesce(a.percent, 0) / 100 end)
                           over (partition by a.student_id, a.assignment_id, (a.submitted_at at time zone 'Asia/Ho_Chi_Minh')::date
                                 order by a.submitted_at, a.id rows between unbounded preceding and 1 preceding) as day_best_before
                from lms_attempts a
                join lms_assignments asg on asg.tenant_id = a.tenant_id and asg.id = a.assignment_id
                where a.tenant_id = :tenantId and lower(coalesce(asg.kind, 'training')) <> 'testing'
                  and (cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))
                  and a.submitted_at >= cast(:rankStart as timestamptz) and a.submitted_at < cast(:to as timestamptz)
                  and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
                  and not exists (select 1 from lms_attempts e
                                  where e.tenant_id = a.tenant_id and e.assignment_id = a.assignment_id and e.student_id = a.student_id
                                    and e.submitted_at < cast(:rankStart as timestamptz)
                                    and lower(e.status) in (:states) and coalesce(e.submitted_count, 0) > 0)
                window w as (partition by a.student_id, a.assignment_id order by a.submitted_at, a.id)
            ) h
            -- the redo waits for the first hand-in's grade: its SUBMIT must be in the ledger first, or the retry lands out of order
            where h.n > 1 and (h.ratio > h.best_before or h.at >= cast(:rulesStart as timestamptz)) and h.status not in ('needs_review', 'review_required')
              and h.first_status not in ('needs_review', 'review_required')
              and h.at >= cast(:from as timestamptz)
            """;

    /**
     * Same params as {@link #FACTS}. Kind PRACTICE (BUG-016): each graded self-practice hand-in (an attempt without assignment)
     * from rankStart on, with its correct answers, question count, quiz and part; the ledger keeps the attempt id in assignment_id.
     * A part done before (same quiz and part) counts only when its percent beats the best before it, as a retry (owner, 10/12/2026).
     */
    /**
     * Self-study for the rank: per Vietnam day (BUG-106) the first run of a part counts again and a retry that day must beat
     * that day's best.
     */
    static final String PRACTICES = practices("""
            , date_trunc(case when a.submitted_at >= cast(:v3Start as timestamptz) then 'week' else 'day' end,
                         a.submitted_at at time zone 'Asia/Ho_Chi_Minh')""");
    /** Self-study for the wallet: the all-time best of a part, as before BUG-106, so the day split adds no coins. */
    static final String WALLET_PRACTICES = practices("");

    private static String practices(String dayPartition) {
        return """
            select p.tenant_id, p.student_id, p.id as assignment_id, p.at, p.started_at, p.total_questions, p.n > 1 as retry, p.quiz_id, p.part,
                   p.run, (p.n = 1 or p.percent > p.best_before) as better, coalesce(p.best_before, 0) / 100.0 as best_before,
                   (select count(*) filter (where ans.correct) from attempt_answers ans
                    where ans.tenant_id = p.tenant_id and ans.attempt_id = p.id) as correct_count,
                   (select count(*) from attempt_answers ans where ans.tenant_id = p.tenant_id and ans.attempt_id = p.id) as answer_count
            from (
                select a.tenant_id, a.student_id, a.id, a.submitted_at as at, a.started_at, a.total_questions, lower(a.status) as status,
                       a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0) as part,
                       coalesce(a.percent, 0) as percent,
                       row_number() over w as n,
                       -- times the part was done this school year (1 Sep - 31 Aug)
                       row_number() over (partition by a.student_id, a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0),
                           extract(year from (a.submitted_at at time zone 'Asia/Ho_Chi_Minh') - interval '8 months')
                           order by a.submitted_at, a.id) as run,
                       max(coalesce(a.percent, 0)) over (w rows between unbounded preceding and 1 preceding) as best_before
                from lms_attempts a
                where a.tenant_id = :tenantId and a.assignment_id is null
                  and (cast(:studentId as varchar) is null or a.student_id = cast(:studentId as varchar))
                  and a.submitted_at < cast(:to as timestamptz)
                  and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0
                window w as (partition by a.student_id, a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0)%s
                             order by a.submitted_at, a.id)
            ) p
            where p.status not in ('needs_review', 'review_required')
              and p.at >= greatest(cast(:from as timestamptz), cast(:rankStart as timestamptz))
              and (p.n = 1 or p.percent > p.best_before or p.at >= cast(:rulesStart as timestamptz))
            """.formatted(dayPartition);
    }

    private static final String ROW ="from student_rank where tenant_id = :t and student_id = :s and season_key = :k";

    private final NamedParameterJdbcTemplate jdbc;
    private final StudentPetService pets;
    private final RankSeasons seasons;

    public StudentRankService(JdbcTemplate jdbc, StudentPetService pets, RankSeasons seasons) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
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
        List<Event> events = events(tenantId, studentId, season).stream().filter(e -> !written.contains(factKey(e))
                && ("REDO".equals(e.kind()) || !written.contains(e.assignmentId() + "|SUBMIT"))).toList();
        if (!created && events.isEmpty()) return;
        Map<LocalDate, Integer> practiced = new java.util.HashMap<>();
        jdbc.query("""
                select cast(at at time zone 'Asia/Ho_Chi_Minh' as date), sum(delta) from student_rank_lp_change
                where tenant_id = :t and student_id = :s and season_key = :k and kind = 'PRACTICE' group by 1
                """, key, rs -> {
            practiced.put(rs.getObject(1, LocalDate.class), rs.getInt(2));
        });
        Result result = RankEngine.run(start, placement[0], seasons.boosts(tenantId), missed, practiced, events);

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
        boolean newFrame = unlockFrames(key, created ? start : null, result, seasonStart);
        // The active frame follows the rank: a promotion to a tier never reached before drops the manual choice (the unlocked
        // frames stay); a replay re-reaching known tiers keeps it.
        if (newFrame && result.moves().stream().anyMatch(m -> "PROMOTED".equals(m.kind()) && !m.toKey().equals(m.fromKey()))) {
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
        jdbc.query(REDOS, factParams(tenantId, studentId, from, to), rs -> {
            if (rs.getBoolean("better")) paid.add(rs.getString("attempt_id"));
        });
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.RANK);
        List<Event> owed = new ArrayList<>();
        jdbc.query(REDOS, factParams(tenantId, studentId, from, to)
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
        State after = RankEngine.move(state, total, false, false);
        Instant now = Instant.now();
        jdbc.update(INSERT_CHANGE, changeRow(key, id, null, "REDO_BACKFILL", total, "REDO_BACKFILL:" + total, after.lp(), after.tier(),
                after.division(), now).addValue("run", owed.size()));
        if (RankEngine.position(state.tier(), state.division()) != RankEngine.position(after.tier(), after.division())) {
            jdbc.update(INSERT_MOVE, moveRow(key, id(id, "move"), "PROMOTED", state.tier(), state.division(), after.tier(),
                    after.division(), now));
        }
        saveState(key, after, placement[0]);
        return total;
    }

    private static final String INSERT_CHANGE = """
            insert into student_rank_lp_change (id, tenant_id, student_id, season_key, assignment_id, kind, delta, reasons, lp_after,
                tier_key, division, at, attempt_id, from_tier, run_no, correct_count, question_count)
            values (:id, :t, :s, :k, :assignment, :kind, :delta, :reasons, :lp, :tier, :division, cast(:at as timestamptz),
                cast(:attempt as varchar), cast(:fromTier as varchar), cast(:run as integer), cast(:correct as integer), cast(:total as integer))
            """;
    private static final String INSERT_MOVE = """
            insert into student_rank_move (id, tenant_id, student_id, season_key, kind, from_key, from_division, to_key, to_division, at)
            values (:id, :t, :s, :k, :kind, :fromKey, :fromDivision, :toKey, :toDivision, cast(:at as timestamptz))
            """;

    private void saveState(MapSqlParameterSource key, State state, Placement placement) {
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
        return jdbc.queryForList("""
                select distinct f.student_id from (""" + FACTS + """
                ) f
                where """ + notPaused("f") + """
                  and not exists (select 1 from student_rank_lp_change c
                                  where c.tenant_id = f.tenant_id and c.student_id = f.student_id and c.season_key = :k
                                    and c.assignment_id = f.assignment_id and c.kind in (f.kind, 'SUBMIT'))
                union
                select r.student_id from (""" + REDOS + """
                ) r
                where """ + notPaused("r") + """
                  and not exists (select 1 from student_rank_lp_change c
                                  where c.tenant_id = r.tenant_id and c.student_id = r.student_id and c.season_key = :k
                                    and c.assignment_id = r.assignment_id and c.kind = 'REDO' and c.attempt_id = r.attempt_id)
                union
                select x.student_id from (""" + PRACTICES + """
                ) x
                where """ + notPaused("x") + """
                  and not exists (select 1 from student_rank_lp_change c
                                  where c.tenant_id = x.tenant_id and c.student_id = x.student_id and c.season_key = :k
                                    and c.assignment_id = x.assignment_id and c.kind = 'PRACTICE')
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
                select distinct f.student_id from (""" + FACTS + """
                ) f
                union
                select x.student_id from (""" + PRACTICES + """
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

    private List<Event> events(String tenantId, String studentId, Season season) {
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
        List<Event> events = new ArrayList<>(jdbc.query(FACTS, params, (rs, n) -> topic(topics,
                event(rs).withBonus(bonus.getOrDefault(rs.getString("assignment_id"), 0)), rs.getString("quiz_id"), 0)));
        events.addAll(jdbc.query(REDOS, params, (rs, n) -> topic(topics,
                event(rs).asRetry(rs.getString("attempt_id"), rs.getInt("run"), rs.getBoolean("better")), rs.getString("quiz_id"), rs.getDouble("best_before"))));
        events.addAll(jdbc.query(PRACTICES, params, (rs, n) -> topic(topics, practiceEvent(rs), rs.getString("quiz_id"), rs.getDouble("best_before"))));
        Map<String, Integer> moduleQuestions = moduleQuestions(tenantId, topics.values().stream().map(t -> (String) t[0]).filter(java.util.Objects::nonNull).distinct().toList());
        events.replaceAll(e -> {
            Object[] t = topics.get(e);
            if (t == null || "MISSED".equals(e.kind())) return e;
            Integer module = t[0] == null ? null : moduleQuestions.get((String) t[0]);
            return e.withTopic(RankEngine.topicXp(e.total(), module), (double) t[1]);
        });
        // An admin pause (exam weeks): nothing in it counts, now or after it ends; a MISSED counts by its deadline, 15 minutes before.
        List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.RANK);
        events.removeIf(e -> RankSeasons.paused(pauses, e.at())
                || "MISSED".equals(e.kind()) && RankSeasons.paused(pauses, e.at().minus(java.time.Duration.ofMinutes(15))));
        return events;
    }

    private static Event topic(Map<Event, Object[]> topics, Event event, String quizId, double bestBefore) {
        topics.put(event, new Object[] {quizId, bestBefore});
        return event;
    }

    /**
     * Questions of each quiz's Module (#269): the active-version questions of the Tu on bank quizzes of the same curriculum
     * level whose topic is not hidden. A quiz with no level is left out.
     * shortcut: does not drop bank quizzes reused by a testing assignment, as the Tu on list does; fine while those are rare.
     */
    private Map<String, Integer> moduleQuestions(String tenantId, List<String> quizIds) {
        Map<String, Integer> result = new java.util.HashMap<>();
        if (quizIds.isEmpty()) return result;
        jdbc.query("""
                select q.id, m.questions
                from lms_quizzes q
                join (select b.level_id, count(vq.id) as questions
                      from lms_quizzes b
                      join curriculum_topics t on t.tenant_id = b.tenant_id and t.id = b.category_id and not t.self_practice_hidden
                      join quiz_versions v on v.tenant_id = b.tenant_id and v.quiz_id = b.id and v.is_active
                      left join quiz_version_questions vq on vq.quiz_version_id = v.id
                      where b.tenant_id = :t and b.deleted_at is null and coalesce(b.kind, 'train') <> 'test'
                        and (b.portal is null or b.portal <> 'teacher') and not b.off_curriculum and b.level_id is not null
                      group by b.level_id) m on m.level_id = q.level_id
                where q.tenant_id = :t and q.id in (:ids)
                """, new MapSqlParameterSource("t", tenantId).addValue("ids", quizIds),
                rs -> { result.put(rs.getString(1), rs.getInt(2)); });
        return result;
    }

    private static Event practiceEvent(ResultSet rs) throws SQLException {
            Instant at = rs.getObject("at", OffsetDateTime.class).toInstant();
            OffsetDateTime started = rs.getObject("started_at", OffsetDateTime.class);
            int questions = rs.getInt("total_questions");
            int total = questions > 0 ? questions : rs.getInt("answer_count");
            return Event.practice(rs.getString("assignment_id"), at, rs.getInt("correct_count"), total,
                    started == null ? null : java.time.Duration.between(started.toInstant(), at),
                    // Before V2_START a run counted per day.
                    at.isBefore(RankEngine.V2_START) ? rs.getBoolean("retry") ? 2 : 1 : rs.getInt("run"), rs.getBoolean("better"));
    }

    /** What identifies a fact in the ledger: assignment and kind, plus the attempt of a retry. */
    static String factKey(Event event) {
        return event.assignmentId() + "|" + event.kind() + (event.attemptId() == null ? "" : "|" + event.attemptId());
    }

    private static Event event(ResultSet rs) throws SQLException {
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
        Event event = Event.submit(assignmentId, at, score10, accuracy, startedAt == null ? null : java.time.Duration.between(startedAt, at),
                RankEngine.expectedTime(limitMinutes, questionCount), rs.getBoolean("late"),
                RankEngine.rushedTime(startedAt, at, limitMinutes, questionCount));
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

    /** Correct answers of a {@link #FACTS} or {@link #REDOS} hand-in; without graded answers the score ratio of the question count stands in. */
    static int correct(ResultSet rs, double score10) throws SQLException {
        return rs.getLong("answer_count") > 0 ? (int) rs.getLong("correct_count") : (int) Math.floor(score10 / 10 * rs.getInt("total_questions") + 1e-9);
    }

    static MapSqlParameterSource factParams(String tenantId, String studentId, OffsetDateTime from, OffsetDateTime to) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("studentId", studentId).addValue("from", from)
                .addValue("to", to).addValue("states", LmsStatePolicy.completedAttemptStates())
                .addValue("rankStart", OffsetDateTime.ofInstant(RankEngine.RANK_START, LeaderboardXp.ZONE))
                .addValue("rulesStart", OffsetDateTime.ofInstant(RankEngine.V2_START, LeaderboardXp.ZONE))
                .addValue("redoDailyStart", OffsetDateTime.ofInstant(RankEngine.REDO_DAILY_START, LeaderboardXp.ZONE))
                .addValue("v3Start", OffsetDateTime.ofInstant(RankEngine.V3_START, LeaderboardXp.ZONE))
                .addValue("penaltyStart", OffsetDateTime.ofInstant(RankEngine.PENALTY_START, LeaderboardXp.ZONE));
    }

    /**
     * A frame opens the first time its tier is reached (V140 student_frame, kept for good); {@code start} only for a new season row.
     * Returns whether a frame opened now.
     */
    private boolean unlockFrames(MapSqlParameterSource key, State start, Result result, Instant seasonStart) {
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
        int[] added = jdbc.batchUpdate("""
                insert into student_frame (tenant_id, student_id, tier_key, unlocked_at, school_year) values (:t, :s, :tier, :day, :year)
                on conflict (tenant_id, student_id, tier_key) do nothing
                """, rows.toArray(SqlParameterSource[]::new));
        return java.util.Arrays.stream(added).anyMatch(n -> n > 0);
    }

    private static MapSqlParameterSource changeRow(MapSqlParameterSource key, String id, String assignmentId, String kind, int delta,
            String reasons, int lpAfter, String tier, Integer division, Instant at) {
        return new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("assignment", assignmentId).addValue("kind", kind)
                .addValue("attempt", null).addValue("fromTier", null).addValue("run", null).addValue("correct", null).addValue("total", null)
                .addValue("delta", delta).addValue("reasons", reasons).addValue("lp", lpAfter).addValue("tier", tier)
                .addValue("division", division).addValue("at", OffsetDateTime.ofInstant(at, LeaderboardXp.ZONE));
    }

    private static SqlParameterSource moveRow(MapSqlParameterSource key, String id, String kind, String fromKey, Integer fromDivision,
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
