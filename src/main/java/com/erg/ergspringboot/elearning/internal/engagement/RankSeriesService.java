package com.erg.ergspringboot.elearning.internal.engagement;

import static com.erg.ergspringboot.elearning.internal.engagement.StudentRankService.INSERT_CHANGE;
import static com.erg.ergspringboot.elearning.internal.engagement.StudentRankService.INSERT_MOVE;
import static com.erg.ergspringboot.elearning.internal.engagement.StudentRankService.ROW;

import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesBackfillResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesBackfillStudentResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesCreditResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesGameResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesSnapshotResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesStateResponse;
import com.erg.ergspringboot.elearning.internal.engagement.ClassLeaderboardService.Manager;
import com.erg.ergspringboot.elearning.internal.engagement.ClassLeaderboardService.Member;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Change;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Move;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Placement;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.PracticeGames;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Reason;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * #272, owner 22/12/2026. A teacher (of the class) or admin cancels a student's promotion series or counts one win by hand, with a
 * reason that is kept; and the admin's one-off make-up of the series stuck since 17/12: the student's series is replayed from the
 * moment it started under the new rules (the first self-study of a day is a game, only its wins count in hindsight) and each
 * assignment whose XP the series cap swallowed gets its own ledger row. A dry run changes nothing; {@code apply} is idempotent.
 */
@Service
public class RankSeriesService {

    static final String BACKFILL = "series-backfill-v1";
    /** At most this many series entries are tried as the anchor of a stuck series (a failed series can leave several). */
    private static final int ANCHOR_TRIES = 8;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final NamedParameterJdbcTemplate jdbc;
    private final StudentRankService ranks;
    private final ClassLeaderboardService leaderboard;
    private final RankSeasons seasons;
    private final LmsReadCacheInvalidator caches;
    /** One transaction per student of the make-up: a failing student rolls back only itself and no lock outlives its own replay. */
    private final TransactionTemplate perStudent;

    public RankSeriesService(JdbcTemplate jdbc, StudentRankService ranks, ClassLeaderboardService leaderboard, RankSeasons seasons,
            PlatformTransactionManager transactions, LmsReadCacheInvalidator caches) {
        this.caches = caches;
        this.perStudent = new TransactionTemplate(transactions);
        this.perStudent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.ranks = ranks;
        this.leaderboard = leaderboard;
        this.seasons = seasons;
    }

    // ---- teacher control ----

    /** CANCEL: the series ends as a lost one (half a division of XP); WIN: one more win, the last one needed promotes. The reason is required. */
    @Transactional
    public RankSeriesStateResponse control(Manager manager, String classId, String studentId, String action, String reason,
            int expectedWins, int expectedLosses) {
        String act = action(action);
        String why = reason(reason);
        Member member = leaderboard.requireMember(manager, classId, studentId);
        String tenantId = manager.tenantId();
        Instant now = Instant.now();
        // Unwritten hand-ins go in first, so the teacher acts on the series the student really has.
        ranks.recompute(tenantId, member.studentId(), now);
        Season season = seasons.at(tenantId, now);
        MapSqlParameterSource key = key(tenantId, member.studentId(), season);
        Stored stored = stored(key, true);
        State before = stored == null ? null : stored.state();
        expect(before, expectedWins, expectedLosses);
        State after = decide(before, stored == null ? 0 : stored.placementLeft(), act, now);
        boolean promoted = !Objects.equals(after.tier(), before.tier());

        String controlId = UUID.randomUUID().toString();
        String id = StudentRankService.id(tenantId, member.studentId(), season.key(), "series-control", controlId);
        String kind = "SERIES_" + act;
        jdbc.update(INSERT_CHANGE, StudentRankService.changeRow(key, id, controlId, kind, 0, "SERIES_MANUAL_" + act + ":0", after.lp(),
                after.tier(), after.division(), now));
        List<Move> moves = new ArrayList<>();
        if (promoted) {
            moves.add(new Move("PROMOTED", before.tier(), before.division(), after.tier(), after.division(), now, 0));
            jdbc.update(INSERT_MOVE, StudentRankService.moveRow(key, StudentRankService.id(id, "move"), "PROMOTED", before.tier(),
                    before.division(), after.tier(), after.division(), now));
        }
        ranks.saveState(key, after, stored.settled());
        Change change = new Change(controlId, kind, now, 0, List.of(new Reason("SERIES_MANUAL_" + act, 0)), after.lp(), after.tier(),
                after.division(), null, before.tier(), 0, null, null);
        ranks.settle(key, null, new Result(after, List.of(change), moves, Set.of(after.tier()), new Placement(0, 0)), season.start().toInstant());
        jdbc.update("""
                insert into student_rank_series_control (id, tenant_id, student_id, class_id, season_key, action, reason, actor_id,
                    state_before, state_after)
                values (:id, :t, :s, :class, :k, :action, :reason, :actor, :before, :after)
                """, new MapSqlParameterSource(key.getValues()).addValue("id", controlId).addValue("class", classId).addValue("action", act)
                .addValue("reason", why).addValue("actor", manager.userId()).addValue("before", describe(before)).addValue("after", describe(after)));
        evict(tenantId, member.authUserId());
        return new RankSeriesStateResponse(member.studentId(), act, after.tier(), after.division(), after.lp(), after.series(),
                after.seriesWins(), after.seriesLosses(), after.seriesGamesLeft(now), promoted);
    }

    /** The client acts on the series it saw: a double click or a stale screen must not count a second win. */
    static void expect(State state, int expectedWins, int expectedLosses) {
        if (state != null && state.series() && (state.seriesWins() != expectedWins || state.seriesLosses() != expectedLosses)) {
            throw new ConflictException("The series changed to " + state.seriesWins() + "-" + state.seriesLosses() + "; reload and try again.");
        }
    }

    /** The class boards, the student's tier and frames are cached: drop them once the change commits. */
    private void evict(String tenantId, String userId) {
        if (userId == null || userId.isBlank()) return;
        caches.evictScopesAfterCommit(tenantId, Map.of("studentTier", List.of(userId), "studentFrames", List.of(userId)));
        leaderboard.evictStudentBoards(tenantId, userId);
    }

    static String action(String action) {
        String act = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        if (!act.equals("CANCEL") && !act.equals("WIN")) throw new BadRequestException("action must be CANCEL or WIN.");
        return act;
    }

    static String reason(String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) throw new BadRequestException("A reason is required.");
        if (why.length() > 500) throw new BadRequestException("The reason is at most 500 characters.");
        return why;
    }

    /** The series after a teacher's {@code act}; the student must have a rank and be in a series. */
    static State decide(State before, int placementLeft, String act, Instant now) {
        if (before == null || before.tier() == null || placementLeft > 0) throw new ConflictException("The student has no rank yet.");
        if (!before.series()) throw new ConflictException("The student is not in a promotion series.");
        return act.equals("CANCEL") ? cancelled(before) : RankEngine.move(before, 0, true, true, now);
    }

    /** A cancelled series ends like a lost one: back to half a division of XP, out of the series. */
    static State cancelled(State series) {
        return new State(series.tier(), series.division(), RankEngine.divisionXp(series.tier()) / 2, false, 0, 0, series.shield());
    }

    // ---- make-up from 17/12 ----

    /** Admin: the students in a series this season ({@code studentId} null = the whole tenant), replayed; written only when {@code apply}. */
    public RankSeriesBackfillResponse backfill(String tenantId, String actorId, boolean apply, String studentId) {
        Instant now = Instant.now();
        Season season = seasons.at(tenantId, now);
        List<String[]> candidates = perStudent.execute(status -> jdbc.query("""
                select r.student_id, s.full_name from student_rank r
                left join lms_students s on s.tenant_id = r.tenant_id and s.id = r.student_id
                where r.tenant_id = :t and r.season_key = :k and r.in_series and r.tier_key is not null
                  and (cast(:sid as varchar) is null or r.student_id = cast(:sid as varchar))
                order by s.full_name, r.student_id
                """, new MapSqlParameterSource("t", tenantId).addValue("k", season.key()).addValue("sid", studentId),
                (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}));
        List<RankSeriesBackfillStudentResponse> items = new ArrayList<>();
        for (String[] candidate : candidates) {
            try {
                items.add(perStudent.execute(status -> one(tenantId, actorId, season, candidate[0], candidate[1], apply, now, status)));
            } catch (RuntimeException failed) {
                items.add(skipped(candidate[0], candidate[1], "ERROR", "Replay failed: " + failed.getClass().getSimpleName(), null));
            }
        }
        int changed = (int) items.stream().filter(i -> "CHANGED".equals(i.status())).count();
        int xp = items.stream().mapToInt(RankSeriesBackfillStudentResponse::xp).sum();
        return new RankSeriesBackfillResponse(apply, RankEngine.PRACTICE_GAMES_START.atZone(LeaderboardXp.ZONE).format(DAY), items.size(),
                changed, xp, items);
    }

    private RankSeriesBackfillStudentResponse one(String tenantId, String actorId, Season season, String studentId, String name,
            boolean apply, Instant now, TransactionStatus transaction) {
        MapSqlParameterSource key = key(tenantId, studentId, season);
        // A dry run does exactly what apply does (pending facts included) and rolls it back, so both show the same result.
        if (!apply) transaction.setRollbackOnly();
        ranks.recompute(tenantId, studentId, now); // locks the row and writes the pending facts first
        // Checked once the row is locked: two applies at the same time cannot both pass.
        if (!jdbc.queryForList("select 1 from student_rank_series_backfill where tenant_id = :t and student_id = :s and season_key = :k "
                + "and name = '" + BACKFILL + "'", key).isEmpty()) {
            return skipped(studentId, name, "ALREADY_APPLIED", "The make-up was already applied to this student.", null);
        }
        Plan plan = plan(tenantId, studentId, season);
        if (plan.note() != null) return skipped(studentId, name, "SKIPPED", plan.note(), plan);
        if (!plan.changed()) return skipped(studentId, name, "NO_CHANGE", null, plan);
        List<RankSeriesGameResponse> games = games(tenantId, plan);
        List<RankSeriesCreditResponse> credits = credits(tenantId, plan);
        int xp = plan.credits().stream().mapToInt(Credit::xp).sum();
        write(tenantId, actorId, season, studentId, plan, xp, now); // a dry run writes too, then rolls back
        if (apply) {
            evict(tenantId, jdbc.queryForList("select auth_user_id from lms_students where tenant_id = :t and id = :s", key, String.class)
                    .stream().findFirst().orElse(null));
        }
        return new RankSeriesBackfillStudentResponse(studentId, name, "CHANGED", null, snapshot(plan.stored()), snapshot(plan.result().state()), xp,
                games, credits);
    }

    private static RankSeriesBackfillStudentResponse skipped(String studentId, String name, String status, String note, Plan plan) {
        RankSeriesSnapshotResponse now = plan == null || plan.stored() == null ? null : snapshot(plan.stored());
        return new RankSeriesBackfillStudentResponse(studentId, name, status, note, now, now, 0, List.of(), List.of());
    }

    /** The replayed series of one student, or {@code note}: why it cannot be replayed (nothing is written then). */
    private Plan plan(String tenantId, String studentId, Season season) {
        MapSqlParameterSource key = key(tenantId, studentId, season);
        Stored stored = stored(key, false);
        if (stored == null || stored.state().tier() == null || !stored.state().series()) {
            return Plan.note(stored == null ? null : stored.state(), "The student is not in a promotion series.");
        }
        List<Row> rows = jdbc.query("""
                select id, assignment_id, kind, attempt_id, delta, tier_key, division, lp_after, at, reasons from student_rank_lp_change
                where tenant_id = :t and student_id = :s and season_key = :k order by at, id
                """, key, (rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6),
                (Integer) rs.getObject(7), rs.getInt(8), rs.getObject(9, OffsetDateTime.class).toInstant(), rs.getString(10)));
        return replay(stored.state(), rows, ranks.events(tenantId, studentId, season), seasons.boosts(tenantId, RankSeasons.XP));
    }

    /** Pure part of {@link #plan}: {@code rows} the student's ledger of the season in order, {@code all} its facts, {@code stored} its state. */
    static Plan replay(State now, List<Row> rows, List<Event> all, List<RankEngine.Boost> boosts) {
        int full = RankEngine.divisionXp(now.tier());
        int start = rows.size();
        while (start > 0 && Objects.equals(rows.get(start - 1).tier(), now.tier()) && Objects.equals(rows.get(start - 1).division(), now.division())) {
            start--;
        }
        List<Integer> anchors = new ArrayList<>();
        for (int i = start; i < rows.size() && anchors.size() < ANCHOR_TRIES; i++) {
            if (rows.get(i).lpAfter() >= full) anchors.add(i);
        }
        if (anchors.isEmpty()) return Plan.note(now, "The start of the series was not found in the XP history.");
        for (int anchor : anchors) {
            Set<String> after = rows.stream().skip(anchor + 1L).map(Row::factKey).collect(Collectors.toSet());
            List<Event> events = all.stream().filter(e -> after.contains(StudentRankService.factKey(e))).toList();
            Set<String> missed = new HashSet<>();
            Map<LocalDate, Integer> practiced = new HashMap<>();
            for (int i = 0; i <= anchor; i++) {
                Row row = rows.get(i);
                if ("MISSED".equals(row.kind())) missed.add(row.assignmentId());
                if ("PRACTICE".equals(row.kind())) practiced.merge(row.at().atZone(LeaderboardXp.ZONE).toLocalDate(), row.delta(), Integer::sum);
            }
            // Self-studies the ledger already counted as a game (the job ran the new rule after the deploy) stay games, won or lost.
            Set<String> counted = rows.stream().skip(anchor + 1L).filter(r -> "PRACTICE".equals(r.kind()) && r.reasons() != null
                    && (r.reasons().contains("SERIES_WIN") || r.reasons().contains("SERIES_LOSS"))).map(Row::assignmentId).collect(Collectors.toSet());
            State start0 = new State(now.tier(), now.division(), full, true, 0, 0, 0);
            Result old = RankEngine.run(start0, Placement.NONE, boosts, missed, practiced, events, PracticeGames.OFF, counted);
            // This entry is not where the stored series began, or the hand-ins do not explain the stored XP: leave the student alone.
            if (!sameSeries(old.state(), now) || old.state().lp() != now.lp()) continue;
            Result fresh = RankEngine.run(start0, Placement.NONE, boosts, missed, practiced, events, PracticeGames.WINS_ONLY, counted);
            return new Plan(now, old, fresh, start0, full, null);
        }
        return Plan.note(now, "The stored series does not match a replay of its hand-ins; left as it is.");
    }

    private static boolean sameSeries(State a, State b) {
        return Objects.equals(a.tier(), b.tier()) && Objects.equals(a.division(), b.division()) && a.series() == b.series()
                && a.seriesWins() == b.seriesWins() && a.seriesLosses() == b.seriesLosses();
    }

    private void write(String tenantId, String actorId, Season season, String studentId, Plan plan, int xp, Instant now) {
        MapSqlParameterSource key = key(tenantId, studentId, season);
        List<SqlParameterSource> changeRows = new ArrayList<>();
        for (Credit credit : plan.credits()) {
            Change change = credit.change();
            String reasons = "SERIES_BACKFILL:" + credit.xp()
                    + change.reasons().stream().filter(r -> r.reason().startsWith("SERIES_")).map(r -> "," + r.reason() + ":0").collect(Collectors.joining());
            String id = StudentRankService.id(tenantId, studentId, season.key(), change.assignmentId(), "SERIES_BACKFILL", backfillAttempt(change));
            // delta 0: the XP counted for the board and the week when the work was done; the make-up XP lives in the reason only.
            changeRows.add(StudentRankService.changeRow(key, id, change.assignmentId(), "SERIES_BACKFILL", 0, reasons, change.lpAfter(),
                    change.tier(), change.division(), change.at()).addValue("attempt", backfillAttempt(change)));
        }
        jdbc.batchUpdate(INSERT_CHANGE, changeRows.toArray(SqlParameterSource[]::new));
        List<SqlParameterSource> moveRows = new ArrayList<>();
        for (Move move : plan.newMoves()) {
            moveRows.add(StudentRankService.moveRow(key, StudentRankService.id(tenantId, studentId, season.key(), "series-backfill-move",
                    move.at().toString(), move.toKey(), String.valueOf(move.toDivision())), move.kind(), move.fromKey(), move.fromDivision(),
                    move.toKey(), move.toDivision(), now)); // now: the student sees the promotion as news
        }
        jdbc.batchUpdate(INSERT_MOVE, moveRows.toArray(SqlParameterSource[]::new));
        State after = plan.result().state();
        ranks.saveState(key, after, stored(key, false).settled());
        ranks.settle(key, null, plan.result(), season.start().toInstant());
        jdbc.update("""
                insert into student_rank_series_backfill (tenant_id, student_id, season_key, name, applied_by, credits, xp, state_before, state_after)
                values (:t, :s, :k, :name, :actor, :credits, :xp, :before, :after)
                """, new MapSqlParameterSource(key.getValues()).addValue("name", BACKFILL).addValue("actor", actorId)
                .addValue("credits", plan.credits().size()).addValue("xp", xp).addValue("before", describe(plan.stored())).addValue("after", describe(after)));
    }

    /** An assignment can have a MISSED and a SUBMIT change: the kind tells their rows apart in the unique key. */
    static String backfillAttempt(Change change) {
        return change.attemptId() != null ? change.attemptId() : change.kind();
    }

    private List<RankSeriesGameResponse> games(String tenantId, Plan plan) {
        Map<String, String> titles = titles(tenantId, plan.result().changes());
        List<RankSeriesGameResponse> games = new ArrayList<>();
        int wins = 0;
        int losses = 0;
        List<Change> fresh = plan.result().changes();
        List<Change> old = plan.old().changes();
        for (int i = 0; i < fresh.size(); i++) {
            Change change = fresh.get(i);
            boolean won = change.reasons().stream().anyMatch(r -> "SERIES_WIN".equals(r.reason()));
            boolean lost = change.reasons().stream().anyMatch(r -> "SERIES_LOSS".equals(r.reason()));
            if (!won && !lost) continue;
            wins += won ? 1 : 0;
            losses += lost ? 1 : 0;
            int seriesGames = RankSeats.seriesGames(change.fromTier(), change.at());
            int needed = RankSeats.seriesWinsNeeded(seriesGames);
            String outcome = wins >= needed ? "PROMOTED" : losses > seriesGames - needed ? "FAILED" : "CONTINUE";
            boolean before = old.get(i).reasons().stream().anyMatch(r -> r.reason().startsWith("SERIES_"));
            games.add(new RankSeriesGameResponse(change.assignmentId(), titles.get(change.assignmentId()), change.kind(), time(change.at()), won, before,
                    wins, losses, outcome));
            if (!"CONTINUE".equals(outcome)) {
                wins = 0;
                losses = 0;
            }
        }
        return games;
    }

    private List<RankSeriesCreditResponse> credits(String tenantId, Plan plan) {
        Map<String, String> titles = titles(tenantId, plan.credits().stream().map(Credit::change).toList());
        return plan.credits().stream().map(c -> {
            String title = titles.get(c.change().assignmentId());
            String day = c.change().at().atZone(LeaderboardXp.ZONE).format(DAY);
            return new RankSeriesCreditResponse(c.change().assignmentId(), title, c.change().kind(), time(c.change().at()), c.xp(),
                    "Bù chuỗi thăng hạng · " + (title == null ? "" : title + " · ") + day);
        }).toList();
    }

    /** Title of each assignment or self-study attempt (a PRACTICE change keeps the attempt id). */
    private Map<String, String> titles(String tenantId, List<Change> changes) {
        List<String> ids = changes.stream().map(Change::assignmentId).filter(Objects::nonNull).distinct().toList();
        Map<String, String> titles = new LinkedHashMap<>();
        if (ids.isEmpty()) return titles;
        jdbc.query("""
                select a.id, a.title from lms_assignments a where a.tenant_id = :t and a.id in (:ids)
                union all
                select pa.id, pq.title from lms_attempts pa join lms_quizzes pq on pq.tenant_id = pa.tenant_id and pq.id = pa.quiz_id
                where pa.tenant_id = :t and pa.id in (:ids)
                """, Map.of("t", tenantId, "ids", ids), rs -> {
            titles.putIfAbsent(rs.getString(1), rs.getString(2));
        });
        return titles;
    }

    // ---- shared ----

    private Stored stored(MapSqlParameterSource key, boolean lock) {
        return jdbc.query("select tier_key, division, lp, in_series, series_wins, series_losses, shield_remaining, placement_left, placement_wins " + ROW
                + (lock ? " for update" : ""), key, rs -> rs.next() ? new Stored(new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3),
                rs.getBoolean(4), rs.getInt(5), rs.getInt(6), rs.getInt(7)), rs.getInt(8), rs.getInt(9)) : null);
    }

    private static MapSqlParameterSource key(String tenantId, String studentId, Season season) {
        return new MapSqlParameterSource("t", tenantId).addValue("s", studentId).addValue("k", season.key());
    }

    private static RankSeriesSnapshotResponse snapshot(State state) {
        return new RankSeriesSnapshotResponse(state.tier(), state.division(), state.lp(), state.series(), state.seriesWins(), state.seriesLosses());
    }

    static String describe(State state) {
        return state.tier() + (state.division() == null ? "" : state.division()) + (state.series()
                ? " series " + state.seriesWins() + "-" + state.seriesLosses() : "") + " xp " + state.lp();
    }

    private static String time(Instant at) {
        return OffsetDateTime.ofInstant(at, LeaderboardXp.ZONE).toString();
    }

    record Stored(State state, int placementLeft, int placementWins) {
        /** The placement after a series change: none left, the wins it had are kept. */
        Placement settled() {
            return new Placement(0, placementWins);
        }
    }

    record Row(String id, String assignmentId, String kind, String attemptId, int delta, String tier, Integer division, int lpAfter,
                       Instant at, String reasons) {
        String factKey() {
            return assignmentId + "|" + kind + (attemptId == null ? "" : "|" + attemptId);
        }
    }

    /** XP of one change that the old run lost to the series cap and the fresh run applied (or a game that now counts, with 0 XP). */
    record Credit(Change change, int xp) { }

    /** {@code result}: the series replayed under the new rules; {@code old}: under the old ones (it must equal what is stored). */
    record Plan(State stored, Result old, Result result, State start, int full, String note) {
        static Plan note(State stored, String note) {
            return new Plan(stored, null, null, null, 0, note);
        }

        boolean changed() {
            return note == null && (!sameSeries(old.state(), result.state()) || old.state().lp() != result.state().lp() || !credits().isEmpty());
        }

        /** Per change: what the fresh run applied to the XP bar beyond what the old run did, so the XP the cap swallowed comes back. */
        List<Credit> credits() {
            List<Credit> credits = new ArrayList<>();
            State previousFresh = start;
            State previousOld = start;
            for (int i = 0; i < result.changes().size(); i++) {
                Change fresh = result.changes().get(i);
                Change before = old.changes().get(i);
                int freshApplied = applied(previousFresh, fresh);
                int oldApplied = Math.max(0, applied(previousOld, before));
                int credit = Math.max(0, freshApplied - oldApplied);
                boolean newGame = fresh.reasons().stream().anyMatch(r -> r.reason().startsWith("SERIES_"))
                        && before.reasons().stream().noneMatch(r -> r.reason().startsWith("SERIES_"));
                if (credit > 0 || newGame) credits.add(new Credit(fresh, credit));
                previousFresh = new State(fresh.tier(), fresh.division(), fresh.lpAfter(), false, 0, 0, 0);
                previousOld = new State(before.tier(), before.division(), before.lpAfter(), false, 0, 0, 0);
            }
            return credits;
        }

        private static int applied(State previous, Change change) {
            boolean same = Objects.equals(previous.tier(), change.tier()) && Objects.equals(previous.division(), change.division());
            return same ? change.lpAfter() - previous.lp() : 0;
        }

        /** Moves of the fresh run that the old run did not make. */
        List<Move> newMoves() {
            return result.moves().stream().filter(m -> old.moves().stream().noneMatch(o -> o.at().equals(m.at()) && o.kind().equals(m.kind())
                    && Objects.equals(o.toKey(), m.toKey()) && Objects.equals(o.toDivision(), m.toDivision()))).toList();
        }
    }
}
