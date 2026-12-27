package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.AssignmentXpPreviewResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassRankStudentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankBoardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankReasonCountResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpChangeResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpReasonResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankMoveResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankResetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankSeasonResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankHistoryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeCatalogResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticePartResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeQuizResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankResponse;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.SelfPracticeParts;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The student's own rank and their school + grade board (V213). */
@Service
public class StudentRankReader {

    static final int RECENT_CHANGES = 20;
    static final int MAX_BOARD = 200;

    private static final String LADDER_SQL = RankEngine.LADDER.stream().map(t -> "'" + t + "'").collect(Collectors.joining(",", "array[", "]"));

    /** The ranked students of a school + grade in the season, competition-ranked by (tier, division, LP). Hidden ones keep their seat. */
    private static final String BOARD = board("c.school_id = :school and c.grade = :grade");
    /** The viewer's class only (owner, 08/12/2026: "Rank lớp"); ranked inside the class, seats stay those of the school + grade. */
    private static final String CLASS_BOARD = BOARD.replaceFirst("with board as", "with grade_board as") + """
            , board as (
                select student_id, full_name, tier_key, division, lp, hidden, frame_key, class_name, school_name, seat,
                       rank() over (order by rank) as rank, count(*) over () as size
                from grade_board
                where class_id = (select v.academic_class_id from lms_students v where v.tenant_id = :t and v.id = :s)
            )
            """;
    /** The grade in every school of the tenant ("Xếp hạng hệ thống"); Thách đấu seats stay per school. */
    private static final String SYSTEM_BOARD = board("c.grade = :grade");
    /** Cao thủ of a grade in every school of the tenant, ranked by XP (Cao thủ has no divisions). */
    private static final String MASTER_BOARD = board("c.grade = :grade and r.tier_key = '" + RankEngine.TOP + "'");

    private static String board(String where) {
        return """
            with board as (
                select r.student_id, s.full_name, r.tier_key, r.division, r.lp, coalesce(s.leaderboard_hidden, false) as hidden,
                       case when fc.student_id is not null then fc.tier_key else r.tier_key end as frame_key,
                       c.id as class_id, c.name as class_name, u.name as school_name,
                       rank() over (order by array_position(%1$s, r.tier_key) desc, coalesce(r.division, 0), r.lp desc) as rank,
                       -- Challenger has exactly RankSeats.CHALLENGER_SEATS seats per school + grade: ties are broken by student id.
                       row_number() over (partition by c.school_id order by array_position(%1$s, r.tier_key) desc, coalesce(r.division, 0),
                                          r.lp desc, r.student_id) as seat,
                       count(*) over () as size
                from student_rank r
                join lms_students s on s.tenant_id = r.tenant_id and s.id = r.student_id
                join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                left join education_units u on u.tenant_id = c.tenant_id and u.id = c.school_id
                left join student_frame_choice fc on fc.tenant_id = r.tenant_id and fc.student_id = r.student_id
                where r.tenant_id = :t and r.season_key = :k and r.tier_key is not null
                  and %2$s
                  and (s.status is null or lower(s.status) in ('active', 'enrolled'))
                  -- a class's test student (preview) holds no seat; it sees itself (:s) on its own board only
                  and (not s.preview or s.id = :s)
            )
            """.formatted(LADDER_SQL, where);
    }

    private final LmsStudentIdentityLookup identities;
    private final NamedParameterJdbcTemplate jdbc;
    private final LmsAssignmentAccessPolicy assignments;
    private final RankSeasons seasons;
    private final RankModuleBudget budget;

    public StudentRankReader(LmsStudentIdentityLookup identities, JdbcTemplate jdbc, LmsAssignmentAccessPolicy assignments, RankSeasons seasons) {
        this.identities = identities;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.assignments = assignments;
        this.seasons = seasons;
        this.budget = new RankModuleBudget(this.jdbc);
    }

    @Transactional(readOnly = true)
    public StudentRankResponse myRank(String tenantId, String userId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        Season season = seasons.at(tenantId, Instant.now());
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId()).addValue("k", season.key());
        State state = currentState(key, season);
        Integer gradeRank = null;
        Integer seat = null;
        int gradeSize = 0;
        StudentTierService.Cohort cohort = cohortOf(tenantId, student.studentId());
        if (cohort != null) {
            MapSqlParameterSource board = new MapSqlParameterSource(key.getValues()).addValue("school", cohort.schoolId()).addValue("grade", cohort.grade());
            gradeSize = jdbc.queryForObject(BOARD + "select count(*) from board", board, Integer.class);
            int[] row = jdbc.query(BOARD + "select rank, seat from board where student_id = :s", board,
                    rs -> rs.next() ? new int[] {rs.getInt(1), rs.getInt(2)} : null);
            if (row != null) {
                gradeRank = row[0];
                seat = row[1];
            }
        }
        int[] placement = placement(key, season);
        return new StudentRankResponse(state.tier(), state.division(), state.lp(), state.series(), state.seriesWins(),
                state.seriesLosses(), state.seriesGamesLeft(Instant.now()),
                RankSeats.challenger(state.tier(), seat), gradeRank, gradeSize, state.shield(), season(season),
                recentChanges(key), pendingMove(key), placement[0], placement[1], nextReset(tenantId), events(tenantId, true),
                seasons.pausedNow(tenantId, RankSeasons.RANK), RankSeats.grandmaster(state.tier(), seat),
                RankSeats.seriesGames(state.tier(), Instant.now()));
    }

    /**
     * Top {@code limit} of the viewer's board, plus the viewer's own row; a hidden student only sees themself.
     * {@code scope}: CLASS = their class, SYSTEM = their grade in every school, anything else = their school + grade.
     */
    @Transactional(readOnly = true)
    public List<RankBoardEntryResponse> gradeRankBoard(String tenantId, String userId, Integer limit, String scope) {
        StudentIdentity student = requireStudent(tenantId, userId);
        StudentTierService.Cohort cohort = cohortOf(tenantId, student.studentId());
        if (cohort == null) return List.of();
        String board = "CLASS".equals(scope) ? CLASS_BOARD : "SYSTEM".equals(scope) ? SYSTEM_BOARD : BOARD;
        int size = Math.max(1, Math.min(MAX_BOARD, limit == null ? 50 : limit));
        MapSqlParameterSource params = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId())
                .addValue("k", seasons.at(tenantId, Instant.now()).key()).addValue("school", cohort.schoolId()).addValue("grade", cohort.grade())
                .addValue("limit", size);
        // (rank, student id) is the seat order within one school, and a stable order across schools.
        List<RankBoardEntryResponse> entries = new ArrayList<>(jdbc.query(board + """
                select * from board
                where student_id = :s or (not hidden and not exists (select 1 from board v where v.student_id = :s and v.hidden))
                order by rank, student_id limit :limit
                """, params, (rs, n) -> entry(rs, n, student.studentId())));
        if (entries.stream().noneMatch(RankBoardEntryResponse::isViewer)) {
            entries.addAll(jdbc.query(board + "select * from board where student_id = :s", params, (rs, n) -> entry(rs, n, student.studentId())));
        }
        return entries;
    }

    /** Cao thủ of the viewer's grade in every school, top {@code limit} by XP, plus the viewer's own row when they are Cao thủ. */
    @Transactional(readOnly = true)
    public List<RankBoardEntryResponse> masterRankBoard(String tenantId, String userId, Integer limit) {
        StudentIdentity student = requireStudent(tenantId, userId);
        StudentTierService.Cohort cohort = cohortOf(tenantId, student.studentId());
        if (cohort == null) return List.of();
        int size = Math.max(1, Math.min(MAX_BOARD, limit == null ? 50 : limit));
        MapSqlParameterSource params = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId())
                .addValue("k", seasons.at(tenantId, Instant.now()).key()).addValue("grade", cohort.grade()).addValue("limit", size);
        // Hidden Cao thủ stay on the board as anonymous rows ("Bạn ẩn tên"); a hidden viewer still sees only themself.
        List<RankBoardEntryResponse> entries = new ArrayList<>(jdbc.query(MASTER_BOARD + """
                select * from board
                where student_id = :s or not exists (select 1 from board v where v.student_id = :s and v.hidden)
                order by rank, student_id limit :limit
                """, params, (rs, n) -> entry(rs, n, student.studentId())));
        if (entries.stream().noneMatch(RankBoardEntryResponse::isViewer)) {
            entries.addAll(jdbc.query(MASTER_BOARD + "select * from board where student_id = :s", params, (rs, n) -> entry(rs, n, student.studentId())));
        }
        return entries;
    }

    /** Marks the move (and every earlier one of its season) as seen; false when it is not the viewer's. */
    @Transactional
    public boolean acknowledgeMove(String tenantId, String userId, String moveId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        return jdbc.update("""
                update student_rank r set moves_seen_until = greatest(coalesce(r.moves_seen_until, '-infinity'::timestamptz), m.at)
                from student_rank_move m
                where m.id = :id and m.tenant_id = r.tenant_id and m.student_id = r.student_id and m.season_key = r.season_key
                  and r.tenant_id = :t and r.student_id = :s
                """, Map.of("id", moveId == null ? "" : moveId, "t", tenantId, "s", student.studentId())) > 0;
    }

    /**
     * "Tự ôn" (BUG-035): the system-bank quizzes of the learner's class curriculum, each cut into parts of at most 30 questions
     * with the learner's best percent per part today (BUG-106: a part earns again each Vietnam day), plus the XP
     * per correct answer of their tier, the 1000 XP daily cap and what
     * they earned from self-practice today (Vietnam day).
     */
    @Transactional(readOnly = true)
    public SelfPracticeCatalogResponse selfPracticeCatalog(String tenantId, String userId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        Season season = seasons.at(tenantId, Instant.now());
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId()).addValue("k", season.key());
        State state = currentState(key, season);
        Integer earned = jdbc.queryForObject("""
                select coalesce(sum(delta), 0) from student_rank_lp_change
                where tenant_id = :t and student_id = :s and season_key = :k and kind = 'PRACTICE'
                  and cast(at at time zone 'Asia/Ho_Chi_Minh' as date) = cast(now() at time zone 'Asia/Ho_Chi_Minh' as date)
                """, key, Integer.class);
        // shortcut: xpPerCorrect stays 0 (kept for the GraphQL contract): practice XP now scales by correct/total of a part,
        // drop the field with a schema change.
        List<String> ids = assignments.selfPracticeQuizIds(tenantId, student.toStudent(tenantId));
        if (ids.isEmpty()) {
            return new SelfPracticeCatalogResponse(0, RankTopicXp.PRACTICE_DAILY_CAP,
                    earned == null ? 0 : earned, List.of());
        }
        MapSqlParameterSource params = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId()).addValue("ids", ids);
        // quizId -> part -> best percent; a pre-BUG-035 attempt (no part) was the whole quiz: key 0.
        Map<String, Map<Integer, Double>> best = new HashMap<>();
        Map<String, Integer> runs = new HashMap<>(); // "quizId|part" -> hand-ins this week
        jdbc.query("""
                select quiz_id, coalesce(cast(policy_snapshot ->> 'part' as integer), 0) as part, max(percent) as best, count(*) as runs
                from lms_attempts
                where tenant_id = :t and student_id = :s and assignment_id is null and quiz_id in (:ids) and submitted_at is not null
                  -- rank v3 (#271): the best of this Vietnam week, as the rank counts it
                  and date_trunc('week', submitted_at at time zone 'Asia/Ho_Chi_Minh') = date_trunc('week', now() at time zone 'Asia/Ho_Chi_Minh')
                group by 1, 2
                """, params, (ResultSet rs) -> {
            best.computeIfAbsent(rs.getString("quiz_id"), k -> new HashMap<>()).put(rs.getInt("part"), rs.getDouble("best"));
            runs.put(rs.getString("quiz_id") + "|" + rs.getInt("part"), rs.getInt("runs"));
        });
        Map<String, Integer> paid = budget.practicePaidThisWeek(key);
        Map<String, Integer> moduleQuestions = budget.moduleQuestions(tenantId, ids);
        List<SelfPracticeQuizResponse> quizzes = jdbc.query("""
                select q.id, q.title, s.name as subject_name, l.name as level_name, t.name as topic_name, n.number as topic_number,
                       (select count(*) from quiz_version_questions vq where vq.quiz_version_id = v.id) as questions
                from lms_quizzes q
                join quiz_versions v on v.tenant_id = q.tenant_id and v.quiz_id = q.id and v.is_active
                left join curriculum_subjects s on s.tenant_id = q.tenant_id and s.id = q.subject_id
                left join curriculum_levels l on l.tenant_id = q.tenant_id and l.id = q.level_id
                left join curriculum_topics t on t.tenant_id = q.tenant_id and t.id = q.category_id
                -- The number assignment names carry (AssignmentReassignNaming.base): a topic hidden from "Tự ôn" keeps its place.
                left join (select id, cast(row_number() over (partition by level_id order by sort_order nulls last, code) as integer) as number
                           from curriculum_topics where tenant_id = :t and lower(coalesce(status, '')) <> 'archived') n on n.id = t.id
                where q.tenant_id = :t and q.id in (:ids)
                order by s.name nulls last, l.sort_order, l.name, t.sort_order, t.code, q.title
                """, params, (rs, n) -> {
            int questions = rs.getInt("questions");
            Map<Integer, Double> scores = best.getOrDefault(rs.getString("id"), Map.of());
            int count = SelfPracticeParts.count(questions);
            List<SelfPracticePartResponse> parts = new ArrayList<>(count);
            for (int part = 1; part <= count; part++) {
                Double score = scores.get(part);
                if (count == 1 && scores.containsKey(0)) score = Math.max(score == null ? 0 : score, scores.get(0));
                int size = SelfPracticeParts.slice(Collections.nCopies(questions, 0), part).size();
                String work = rs.getString("id") + "|" + part;
                int max = RankTopicXp.practiceWeekMax(size, moduleQuestions.get(rs.getString("id")), Instant.now());
                parts.add(new SelfPracticePartResponse(part, size, score, runs.getOrDefault(work, 0), max,
                        Math.max(0, max - paid.getOrDefault(work, 0))));
            }
            return new SelfPracticeQuizResponse(rs.getString("id"), rs.getString("title"), rs.getString("subject_name"),
                    rs.getString("level_name"), rs.getString("topic_name"), rs.getObject("topic_number", Integer.class), questions, parts);
        });
        return new SelfPracticeCatalogResponse(0, RankTopicXp.PRACTICE_DAILY_CAP,
                earned == null ? 0 : earned, quizzes);
    }

    /** Runtime question ids of one self-practice part, in version order (the player plays only these); empty when not open. */
    @Transactional(readOnly = true)
    public List<String> selfPracticePartQuestionIds(String tenantId, String userId, String quizId, int part) {
        StudentIdentity student = requireStudent(tenantId, userId);
        if (!assignments.selfPracticeQuizIds(tenantId, student.toStudent(tenantId)).contains(quizId)) return List.of();
        List<String> all = jdbc.queryForList("""
                select vq.runtime_question_id from quiz_version_questions vq
                join quiz_versions v on v.id = vq.quiz_version_id and v.tenant_id = :t and v.quiz_id = :q and v.is_active
                order by vq.order_index
                """, new MapSqlParameterSource("t", tenantId).addValue("q", quizId), String.class);
        return SelfPracticeParts.slice(all, part);
    }

    /** The stored rank of the season; before the sweep writes it, what the roll-over from last season will be. */
    private State currentState(MapSqlParameterSource key, Season season) {
        State state = jdbc.query("""
                select tier_key, division, lp, in_series, series_wins, series_losses, shield_remaining from student_rank
                where tenant_id = :t and student_id = :s and season_key = :k
                """, key, rs -> rs.next() ? new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3),
                rs.getBoolean(4), rs.getInt(5), rs.getInt(6), rs.getInt(7)) : null);
        if (state != null) return state;
        State previous = jdbc.query("""
                select tier_key, division, lp from student_rank where tenant_id = :t and student_id = :s and season_key = :p
                """, new MapSqlParameterSource(key.getValues()).addValue("p", season.previous().key()),
                rs -> rs.next() ? State.of(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3)) : null);
        return RankEngine.seasonStart(previous, season.placement() && previous != null && previous.tier() != null);
    }

    /** Placement games left and won this season; before the sweep writes the row, a season that starts at a reset owes all of them. */
    private int[] placement(MapSqlParameterSource key, Season season) {
        int[] stored = jdbc.query("select placement_left, placement_wins from student_rank where tenant_id = :t and student_id = :s and season_key = :k",
                key, rs -> rs.next() ? new int[] {rs.getInt(1), rs.getInt(2)} : null);
        if (stored != null) return stored;
        if (!season.placement()) return new int[2];
        String previousTier = jdbc.query("select tier_key from student_rank where tenant_id = :t and student_id = :s and season_key = :p",
                new MapSqlParameterSource(key.getValues()).addValue("p", season.previous().key()), rs -> rs.next() ? rs.getString(1) : null);
        return previousTier == null ? new int[2] : new int[] {RankEngine.PLACEMENT_GAMES, 0};
    }

    /** The next reset after today (Vietnam day), for the students' notice. */
    private RankResetResponse nextReset(String tenantId) {
        return jdbc.query("""
                select starts_on, name, announcement from student_rank_reset
                where tenant_id = :t and starts_on > cast(now() at time zone 'Asia/Ho_Chi_Minh' as date)
                order by starts_on limit 1
                """, Map.of("t", tenantId), rs -> rs.next() ? reset(rs, 0) : null);
    }

    /** {@code current}: only events not over yet (running or upcoming), soonest first; otherwise every event, newest first. */
    List<RankEventResponse> events(String tenantId, boolean current) {
        return jdbc.query("select * from student_rank_event where tenant_id = :t" + (current ? " and ends_at > now() order by starts_at, id"
                : " order by starts_at desc, id"), Map.of("t", tenantId), StudentRankReader::event);
    }

    List<RankResetResponse> resets(String tenantId) {
        return jdbc.query("select starts_on, name, announcement from student_rank_reset where tenant_id = :t order by starts_on desc",
                Map.of("t", tenantId), StudentRankReader::reset);
    }

    static RankResetResponse reset(ResultSet rs, int row) throws SQLException {
        return new RankResetResponse(rs.getObject("starts_on", LocalDate.class).toString(), rs.getString("name"), rs.getString("announcement"));
    }

    static RankEventResponse event(ResultSet rs, int row) throws SQLException {
        return new RankEventResponse(rs.getString("id"), rs.getString("title"), rs.getString("note"), time(rs, "starts_at"), time(rs, "ends_at"),
                rs.getDouble("multiplier"), rs.getString("kind"), rs.getString("species"));
    }

    /** BUG-099: the student's ledger of every season and every tier move, newest first (the caller checked the teacher's scope). */
    @Transactional(readOnly = true)
    public StudentRankHistoryResponse history(String tenantId, String studentId, String name) {
        return history(tenantId, studentId, name, false);
    }

    public StudentRankHistoryResponse history(String tenantId, String studentId, String name, boolean teacher) {
        Season season = seasons.at(tenantId, Instant.now());
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", studentId).addValue("k", season.key());
        State state = currentState(key, season);
        int[] placement = placement(key, season);
        List<RankLpChangeResponse> changes = jdbc.query((teacher ? TEACHER_CHANGES : ALL_CHANGES)
                + "order by c.at desc, c.id desc limit " + HISTORY_LIMIT, key, StudentRankReader::change);
        List<RankMoveResponse> moves = jdbc.query("select * from student_rank_move where tenant_id = :t and student_id = :s order by at desc, id desc limit "
                + HISTORY_LIMIT, key, (rs, n) -> move(rs));
        return new StudentRankHistoryResponse(studentId, name, state.tier(), state.division(), state.lp(), placement[0], placement[1],
                season(season), changes, moves);
    }

    /** The signed-in student's own {@link #history}: every XP row, so they can check each one. */
    @Transactional(readOnly = true)
    public StudentRankHistoryResponse myHistory(String tenantId, String userId) {
        return history(tenantId, requireStudent(tenantId, userId).studentId(), null);
    }

    /**
     * XP the next hand-in of the assignment can still earn, by RankEngine's rules (the player shows it before the hand-in):
     * a first hand-in in full, a retry that beats the best its share of it ({@code counts} = first hand-in), times the tier's percent.
     */
    @Transactional(readOnly = true)
    public AssignmentXpPreviewResponse assignmentXpPreview(String tenantId, String userId, String assignmentId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        MapSqlParameterSource params = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId()).addValue("a", assignmentId)
                .addValue("v6", OffsetDateTime.ofInstant(RankTopicXp.V6_START, LeaderboardXp.ZONE));
        record Facts(OffsetDateTime dueAt, Integer limit, int handIns, String quizId, double best) { }
        Facts facts = jdbc.query("""
                select a.due_at, a.max_duration_minutes, a.quiz_id,
                       (select coalesce(max(case when x.max_score > 0 then coalesce(x.score, 0) / x.max_score else coalesce(x.percent, 0) / 100 end), 0)
                        from lms_attempts x where x.tenant_id = a.tenant_id and x.assignment_id = a.id and x.student_id = :s
                               and x.submitted_at is not null and coalesce(x.submitted_count, 0) > 0
                               and (x.submitted_at < :v6 or x.score >= x.max_score * 0.5 or x.percent >= 50)) as best,
                       (select count(*) from lms_attempts x where x.tenant_id = a.tenant_id and x.assignment_id = a.id and x.student_id = :s
                               and x.submitted_at is not null and coalesce(x.submitted_count, 0) > 0) as hand_ins
                from lms_assignments a where a.tenant_id = :t and a.id = :a
                """, params, rs -> rs.next() ? new Facts(rs.getObject("due_at", OffsetDateTime.class),
                (Integer) rs.getObject("max_duration_minutes"), rs.getInt("hand_ins"), rs.getString("quiz_id"), rs.getDouble("best")) : null);
        if (facts == null) throw new ResourceNotFoundException("Assignment was not found.");
        boolean late = facts.dueAt() != null && Instant.now().isAfter(facts.dueAt().toInstant());
        RankEngine.Rules rules = RankEngine.Rules.at(Instant.now());
        int deadlineXp = late ? rules.late() : rules.onTime();
        int run = facts.handIns() + 1;
        if (!Instant.now().isBefore(RankEngine.V3_START)) {
            boolean bonusPaid = !jdbc.queryForList("select 1 from student_rank_lp_change where tenant_id = :t and student_id = :s "
                    + "and assignment_id = :a and reasons like '%BONUS_90:%' limit 1", params).isEmpty();
            return v3Preview(tenantId, facts.quizId(), bonusPaid, run, facts.best(), rules, deadlineXp, facts.limit(), facts.dueAt());
        }
        Season season = seasons.at(tenantId, Instant.now());
        int tierPct = rules.tierPct(currentState(params.addValue("k", season.key()), season).tier());
        int gained = RankTopicXp.retryXp(rules, rules.accuracy() + rules.speed() + (run > 1 || !late ? deadlineXp : 0), run);
        int max = (int) Math.round(gained * tierPct / 100.0) + (run == 1 && late ? deadlineXp : 0);
        return new AssignmentXpPreviewResponse(run == 1, rules.accuracy(), rules.speed(),
                (int) Math.round(RankEngine.SPEED_MIN_ACCURACY * 100), facts.limit(), (int) RankEngine.EXPECTED_PER_QUESTION.toSeconds(),
                deadlineXp, facts.dueAt() == null ? null : facts.dueAt().atZoneSameInstant(LeaderboardXp.ZONE).toOffsetDateTime().toString(),
                max, rules.retryPct(run), tierPct);
    }

    /**
     * Rank V3: a 100% hand-in earns the topic's XP over the best so far plus the topic's XP once (at the first 100%, from V4
     * at the first 90%; no tier multiplier, no retry steps); only a first hand-in adds speed and on-time (or the late penalty). retryPct and tierPct
     * are 100: nothing scales the XP.
     */
    private AssignmentXpPreviewResponse v3Preview(String tenantId, String quizId, boolean bonusPaid, int run, double best, RankEngine.Rules rules,
            int deadlineXp, Integer limit, OffsetDateTime dueAt) {
        int topic = budget.topicXp(tenantId, quizId);
        int accuracy = (int) Math.round(topic * (1 - Math.min(1, best))) + (best < 1 && !bonusPaid ? topic : 0);
        boolean first = run == 1;
        int speed = first ? rules.speed() : 0;
        int deadline = first ? deadlineXp : 0;
        return new AssignmentXpPreviewResponse(first || accuracy > 0, accuracy, speed, (int) Math.round(RankEngine.SPEED_MIN_ACCURACY * 100), limit,
                (int) RankEngine.EXPECTED_PER_QUESTION.toSeconds(), deadline,
                dueAt == null ? null : dueAt.atZoneSameInstant(LeaderboardXp.ZONE).toOffsetDateTime().toString(), accuracy + speed + deadline, 100, 100);
    }

    /** The viewer's ledger rows of one assignment this season (SUBMIT, MISSED, REDO), newest first: the result screen's XP breakdown. */
    @Transactional(readOnly = true)
    public List<RankLpChangeResponse> assignmentRankChanges(String tenantId, String userId, String assignmentId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        return jdbc.query(CHANGES + "and c.assignment_id = :a order by c.at desc, c.id desc", new MapSqlParameterSource("t", tenantId)
                .addValue("s", student.studentId()).addValue("k", seasons.at(tenantId, Instant.now()).key()).addValue("a", assignmentId),
                StudentRankReader::change);
    }

    /**
     * Rank of every member of a class this season (the caller checked the teacher's scope), with the season's XP, reason counts and
     * latest move; grade rank on the board of the class's own school + grade.
     */
    @Transactional(readOnly = true)
    public List<ClassRankStudentResponse> classRanks(String tenantId, String classId, Map<String, String> namesById) {
        if (namesById.isEmpty()) return List.of();
        Season season = seasons.at(tenantId, Instant.now());
        MapSqlParameterSource params = new MapSqlParameterSource("t", tenantId).addValue("s", "").addValue("k", season.key())
                .addValue("ids", namesById.keySet())
                .addValue("since", season.start().toOffsetDateTime()); // owner, 08/12/2026: the stats count the whole season, not the week
        Map<String, State> states = new HashMap<>();
        jdbc.query("""
                select student_id, tier_key, division, lp, in_series, series_wins, series_losses from student_rank
                where tenant_id = :t and season_key = :k and student_id in (:ids)
                """, params, rs -> { states.put(rs.getString(1), new State(rs.getString(2), (Integer) rs.getObject(3), rs.getInt(4),
                rs.getBoolean(5), rs.getInt(6), rs.getInt(7), 0)); });
        Map<String, int[]> board = new HashMap<>(); // rank, seat, size
        String[] cohort = jdbc.query("""
                select school_id, grade from academic_classes where tenant_id = :t and id = :c and school_id is not null and grade is not null
                """, Map.of("t", tenantId, "c", classId), rs -> rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null);
        if (cohort != null) {
            jdbc.query(BOARD + "select student_id, rank, seat, size from board where student_id in (:ids)",
                    new MapSqlParameterSource(params.getValues()).addValue("school", cohort[0]).addValue("grade", cohort[1]),
                    rs -> { board.put(rs.getString(1), new int[] {rs.getInt(2), rs.getInt(3), rs.getInt(4)}); });
        }
        Map<String, Integer> weekXp = new HashMap<>();
        Map<String, Map<String, int[]>> reasons = new HashMap<>(); // reason -> count, delta
        jdbc.query("""
                select student_id, delta, reasons from student_rank_lp_change
                where tenant_id = :t and student_id in (:ids) and season_key = :k and at >= :since and kind <> 'SEASON_RESET'
                """, params, rs -> {
            String id = rs.getString(1);
            weekXp.merge(id, rs.getInt(2), Integer::sum);
            for (RankEngine.Reason reason : RankEngine.parseReasons(rs.getString(3))) {
                if ("SERIES_BACKFILL".equals(reason.reason())) continue; // already counted when the work was done: not this week's XP
                int[] sum = reasons.computeIfAbsent(id, key -> new java.util.LinkedHashMap<>()).computeIfAbsent(reason.reason(), key -> new int[2]);
                sum[0]++;
                sum[1] += reason.delta();
            }
        });
        Map<String, RankMoveResponse> moves = new HashMap<>();
        jdbc.query("""
                select distinct on (student_id) * from student_rank_move
                where tenant_id = :t and student_id in (:ids) and season_key = :k and at >= :since
                order by student_id, at desc, id desc
                """, params, rs -> { moves.put(rs.getString("student_id"), new RankMoveResponse(rs.getString("id"), rs.getString("kind"),
                rs.getString("from_key"), (Integer) rs.getObject("from_division"), rs.getString("to_key"), (Integer) rs.getObject("to_division"),
                time(rs, "at"))); });
        List<ClassRankStudentResponse> result = new ArrayList<>();
        namesById.forEach((id, name) -> {
            State state = states.get(id);
            int[] place = board.get(id);
            String tier = state == null ? null : state.tier();
            Integer seat = place == null ? null : place[1];
            result.add(new ClassRankStudentResponse(id, name, tier, state == null ? null : state.division(), state == null ? 0 : state.lp(),
                    RankSeats.challenger(tier, seat),
                    place == null ? null : place[0], place == null ? 0 : place[2], weekXp.getOrDefault(id, 0),
                    reasons.getOrDefault(id, Map.of()).entrySet().stream()
                            .map(e -> new RankReasonCountResponse(e.getKey(), e.getValue()[0], e.getValue()[1])).toList(),
                    moves.get(id), state != null && state.series(), state == null ? 0 : state.seriesWins(),
                    state == null ? 0 : state.seriesLosses(), RankSeats.grandmaster(tier, seat), RankSeats.seriesGames(tier, Instant.now())));
        });
        return result;
    }

    /** A school year of hand-ins, self-study and missed work stays far below this. */
    static final int HISTORY_LIMIT = 3000;

    /** A Kiểm tra whose result is not released yet (LmsResultRelease): the student's own row carries no result details. */
    private static final String HELD = """
            (a.kind = 'testing' and coalesce(a.due_at, a.start_at + make_interval(mins => nullif(a.max_duration_minutes, 0)))
                + interval '90 seconds' > now())""";
    private static final String ALL_CHANGES = """
            select c.id, c.delta, c.reasons, c.assignment_id, coalesce(a.title, pq.title) as title, c.at, c.lp_after, c.tier_key, c.division,
                   c.kind, c.from_tier, c.run_no, c.correct_count, c.question_count, null as note, null as actor_name,
            """ + HELD + """
             as held
            from student_rank_lp_change c
            left join lms_assignments a on a.tenant_id = c.tenant_id and a.id = c.assignment_id
            -- A PRACTICE row keeps the attempt id in assignment_id: its title is the quiz's.
            left join lms_attempts pa on c.kind in ('PRACTICE', 'SERIES_BACKFILL') and pa.tenant_id = c.tenant_id and pa.id = c.assignment_id
            left join lms_quizzes pq on pq.tenant_id = pa.tenant_id and pq.id = pa.quiz_id
            where c.tenant_id = :t and c.student_id = :s
            """;
    /** The teacher's history: also the reason and the name of whoever cancelled or won a series by hand (never shown to the student). */
    private static final String TEACHER_CHANGES = ALL_CHANGES.replace(HELD, "false")
            .replace("null as note, null as actor_name", "sc.reason as note, u.full_name as actor_name")
            .replace("from student_rank_lp_change c\n", """
                    from student_rank_lp_change c
                    left join student_rank_series_control sc on c.kind in ('SERIES_CANCEL', 'SERIES_WIN')
                        and sc.tenant_id = c.tenant_id and sc.id = c.assignment_id
                    left join users u on u.id = sc.actor_id and u.tenant_id = c.tenant_id
                    """);
    private static final String CHANGES = ALL_CHANGES + "and c.season_key = :k\n";

    private List<RankLpChangeResponse> recentChanges(MapSqlParameterSource key) {
        return jdbc.query(CHANGES + "order by c.at desc, c.id desc limit " + RECENT_CHANGES, key, StudentRankReader::change);
    }

    private static RankLpChangeResponse change(ResultSet rs, int row) throws SQLException {
        Instant at = rs.getObject("at", OffsetDateTime.class).toInstant();
        RankEngine.Rules rules = RankEngine.Rules.at(at);
        boolean v3 = !at.isBefore(RankEngine.V3_START); // V3 has no retry steps and no tier multiplier to explain
        Integer run = (Integer) rs.getObject("run_no");
        String fromTier = rs.getString("from_tier");
        boolean held = rs.getBoolean("held");
        return new RankLpChangeResponse(rs.getString("id"), rs.getInt("delta"),
                RankEngine.parseReasons(held ? null : rs.getString("reasons")).stream().map(r -> new RankLpReasonResponse(r.reason(), r.delta())).toList(),
                rs.getString("assignment_id"), rs.getString("title"), time(rs, "at"), rs.getInt("lp_after"), rs.getString("tier_key"),
                (Integer) rs.getObject("division"), rs.getString("kind"), run, held ? null : (Integer) rs.getObject("correct_count"),
                held ? null : (Integer) rs.getObject("question_count"), run == null || v3 ? null : rules.retryPct(run),
                fromTier == null || v3 ? null : rules.tierPct(fromTier),
                rs.getString("note"), rs.getString("actor_name"));
    }

    /** The newest move of the season after the last acknowledged one. */
    private RankMoveResponse pendingMove(MapSqlParameterSource key) {
        return jdbc.query("""
                select m.* from student_rank_move m
                where m.tenant_id = :t and m.student_id = :s and m.season_key = :k
                  and m.at > coalesce((select r.moves_seen_until from student_rank r
                                       where r.tenant_id = :t and r.student_id = :s and r.season_key = :k), '-infinity'::timestamptz)
                order by m.at desc, m.id desc limit 1
                """, key, rs -> rs.next() ? move(rs) : null);
    }

    private static RankMoveResponse move(ResultSet rs) throws SQLException {
        return new RankMoveResponse(rs.getString("id"), rs.getString("kind"), rs.getString("from_key"),
                (Integer) rs.getObject("from_division"), rs.getString("to_key"), (Integer) rs.getObject("to_division"), time(rs, "at"));
    }

    /** {@code row}: position in the result, so an anonymous row gets a key unique within the board. */
    private static RankBoardEntryResponse entry(ResultSet rs, int row, String viewerId) throws SQLException {
        String tier = rs.getString("tier_key");
        int rank = rs.getInt("rank");
        boolean viewer = viewerId.equals(rs.getString("student_id"));
        boolean challenger = RankSeats.challenger(tier, rs.getInt("seat"));
        boolean grandmaster = RankSeats.grandmaster(tier, rs.getInt("seat"));
        if (rs.getBoolean("hidden") && !viewer) {
            // Nothing that identifies the student: the id is replaced by a key unique within the board.
            return new RankBoardEntryResponse(rank, "hidden-" + row, "", tier, (Integer) rs.getObject("division"),
                    rs.getInt("lp"), challenger, false, null, null, null, true, grandmaster);
        }
        return new RankBoardEntryResponse(rank, rs.getString("student_id"), rs.getString("full_name"), tier, (Integer) rs.getObject("division"),
                rs.getInt("lp"), challenger, viewer, rs.getString("frame_key"), rs.getString("school_name"), rs.getString("class_name"),
                rs.getBoolean("hidden"), grandmaster);
    }

    private static RankSeasonResponse season(Season season) {
        return new RankSeasonResponse(season.key(), season.label(), season.startsOn().toString(), season.endsOn().toString());
    }

    private static String time(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).atZoneSameInstant(LeaderboardXp.ZONE).toOffsetDateTime().toString();
    }

    private StudentTierService.Cohort cohortOf(String tenantId, String studentId) {
        return jdbc.query("""
                select c.school_id, c.grade from lms_students s
                join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                where s.tenant_id = :t and s.id = :s and c.school_id is not null and c.grade is not null
                """, Map.of("t", tenantId, "s", studentId), rs -> rs.next() ? new StudentTierService.Cohort(tenantId, rs.getString(1), rs.getString(2)) : null);
    }

    private StudentIdentity requireStudent(String tenantId, String userId) {
        StudentIdentity student = identities.byAuthUser(tenantId, userId);
        if (!student.exists()) throw new ResourceNotFoundException("Authenticated student was not found.");
        return student;
    }
}
