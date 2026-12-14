package com.erg.ergspringboot.lms.internal.readmodel;

import com.erg.ergspringboot.lms.LmsStatePolicy;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Teacher view of what a class did: every hand-in (assignment and self-study) with the XP and coins the engagement ledgers gave it. */
@Component
// Without a tenant-aware transaction the tenant GUC is never set and RLS hides every row from the runtime role.
@Transactional(value = "postgresTransactionManager", readOnly = true)
public class LmsClassActivityReader {

    // shortcut: one request carries the whole window; past this many rows the oldest are cut and "truncated" says so, page it then.
    static final int MAX_ROWS = 5_000;
    static final Duration DEFAULT_WINDOW = Duration.ofDays(60);
    private static final int MAX_STUDENTS = 200;
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    // Same class rule and preview exclusion as ClassStudentScoreRepository.IN_RECIPIENT_CLASS; self-study belongs to the student's class.
    private static final String ROWS = """
            with handed as (
                select a.id, a.student_id, a.assignment_id, a.quiz_id,
                       case when a.assignment_id is null then coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0) end as part,
                       a.score, a.max_score, a.percent, a.started_at, a.submitted_at,
                       coalesce(asg.title, q.title) as title,
                       row_number() over (partition by a.student_id, coalesce(a.assignment_id,
                               a.quiz_id || '|' || coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0))
                           order by a.submitted_at, a.id) as attempt_number
                from lms_attempts a
                left join lms_assignments asg on asg.tenant_id = a.tenant_id and asg.id = a.assignment_id
                left join lms_quizzes q on q.tenant_id = a.tenant_id and q.id = a.quiz_id
                where a.tenant_id = :t and lower(a.status) in (:states) and a.submitted_at is not null and a.submitted_at < :to
                  and ((a.assignment_id is not null
                        and (asg.academic_class_id = :c or asg.id in (
                            select r.assignment_id from assignment_recipients r where r.tenant_id = :t and r.class_id = :c))
                        and (exists (select 1 from assignment_recipients own
                                where own.assignment_id = asg.id and own.student_id = a.student_id and own.class_id = :c)
                             or (asg.academic_class_id = :c and not exists (select 1 from assignment_recipients anyrow
                                where anyrow.assignment_id = asg.id and anyrow.student_id = a.student_id))))
                       or (a.assignment_id is null and exists (select 1 from lms_students mine
                                where mine.tenant_id = a.tenant_id and mine.id = a.student_id and mine.academic_class_id = :c)))
                  and not exists (select 1 from lms_students p where p.tenant_id = a.tenant_id and p.preview = true
                                and (p.id = a.student_id or p.auth_user_id = a.student_id))
            )
            select h.*,
                   (select sum(lp.delta)::int from student_rank_lp_change lp
                    where lp.tenant_id = :t and lp.student_id = h.student_id
                      and (lp.attempt_id = h.id
                           or (lp.kind = 'PRACTICE' and lp.assignment_id = h.id)
                           or (h.attempt_number = 1 and lp.kind = 'SUBMIT' and lp.attempt_id is null and lp.assignment_id = h.assignment_id))) as xp,
                   (select sum(l.coins_delta)::int from student_wallet_ledger l
                    where l.tenant_id = :t and l.student_id = h.student_id
                      and (l.attempt_id = h.id
                           or (h.attempt_number = 1 and l.kind = 'EARN' and l.attempt_id is null and l.assignment_id = h.assignment_id))) as coins
            from handed h
            where h.submitted_at >= :from
            order by h.submitted_at desc, h.id
            limit :limit
            """;

    private static final String STUDENTS = """
            select s.id, s.student_code, s.full_name,
                   (select coalesce(sum(lp.delta), 0) from student_rank_lp_change lp
                    where lp.tenant_id = s.tenant_id and lp.student_id = s.id and lp.season_key = :season) as season_xp,
                   (select w.coins from student_wallet w where w.tenant_id = s.tenant_id and w.student_id = s.id) as coins
            from lms_students s
            where s.tenant_id = :t and s.preview = false and (s.academic_class_id = :c %s)
            order by s.full_name, s.id
            limit %d
            """;

    private final NamedParameterJdbcTemplate jdbc;

    LmsClassActivityReader(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    ClassActivity activity(String tenantId, String classId, Instant from, Instant to) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("t", tenantId).addValue("c", classId)
                .addValue("states", LmsStatePolicy.completedAttemptStates())
                .addValue("from", Timestamp.from(from)).addValue("to", Timestamp.from(to))
                .addValue("limit", MAX_ROWS + 1)
                .addValue("season", seasonKey(tenantId, Instant.now()));
        List<ActivityRow> rows = jdbc.query(ROWS, params, (rs, n) -> row(rs));
        boolean truncated = rows.size() > MAX_ROWS;
        if (truncated) rows = rows.subList(0, MAX_ROWS);

        Set<String> active = new LinkedHashSet<>();
        rows.forEach(r -> active.add(r.studentId()));
        params.addValue("ids", active);
        String sql = STUDENTS.formatted(active.isEmpty() ? "" : "or s.id in (:ids)", MAX_STUDENTS);
        Map<String, ActivityStudent> students = new LinkedHashMap<>();
        jdbc.query(sql, params, rs -> {
            students.put(rs.getString("id"), new ActivityStudent(rs.getString("id"), rs.getString("student_code"),
                    rs.getString("full_name"), 0, 0, rs.getInt("season_xp"), rs.getInt("coins"), null));
        });
        return new ClassActivity(classId, from.toString(), to.toString(), totals(students, rows), rows, truncated);
    }

    /** Adds the window's hand-in counts and last hand-in to each student; rows are newest first. */
    static List<ActivityStudent> totals(Map<String, ActivityStudent> students, List<ActivityRow> rows) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, String> last = new LinkedHashMap<>();
        for (ActivityRow r : rows) {
            int[] c = counts.computeIfAbsent(r.studentId(), k -> new int[2]);
            c["PRACTICE".equals(r.kind()) ? 1 : 0]++;
            last.putIfAbsent(r.studentId(), r.submittedAt());
        }
        List<ActivityStudent> result = new ArrayList<>();
        for (ActivityStudent s : students.values()) {
            int[] c = counts.getOrDefault(s.id(), new int[2]);
            result.add(new ActivityStudent(s.id(), s.studentCode(), s.fullName(), c[0], c[1], s.seasonXp(), s.coins(), last.get(s.id())));
        }
        return result;
    }

    /** RankEngine.Season's key: the admin's latest reset this school year that has started ("2027-01-15"), else the year's. */
    private String seasonKey(String tenantId, Instant at) {
        String year = seasonKey(at);
        LocalDate today = at.atZone(ZONE).toLocalDate();
        LocalDate reset = jdbc.queryForObject("""
                select max(starts_on) from student_rank_reset where tenant_id = :t and starts_on between :from and :today
                """, new MapSqlParameterSource("t", tenantId).addValue("from", LocalDate.of(Integer.parseInt(year.substring(0, 4)), 9, 1))
                .addValue("today", today), LocalDate.class);
        return reset == null ? year : reset.toString();
    }

    /** Rank season key ("2026-2027"): the school year runs 1 Sep - 31 Aug, as RankEngine.Season counts it. */
    static String seasonKey(Instant at) {
        LocalDate day = at.atZone(ZONE).toLocalDate();
        int start = day.getMonthValue() >= 9 ? day.getYear() : day.getYear() - 1;
        return start + "-" + (start + 1);
    }

    private static ActivityRow row(ResultSet rs) throws SQLException {
        Instant started = instant(rs, "started_at");
        Instant submitted = instant(rs, "submitted_at");
        Integer seconds = started == null || submitted == null || submitted.isBefore(started) ? null
                : (int) Math.min(Integer.MAX_VALUE, Duration.between(started, submitted).getSeconds());
        String assignmentId = rs.getString("assignment_id");
        return new ActivityRow(rs.getString("id"), rs.getString("student_id"), assignmentId == null ? "PRACTICE" : "ASSIGNMENT",
                assignmentId, rs.getString("quiz_id"), rs.getString("title"), rs.getObject("part", Integer.class),
                rs.getInt("attempt_number"), rs.getObject("score", Double.class), rs.getObject("max_score", Double.class),
                rs.getObject("percent", Double.class), started == null ? null : started.toString(),
                submitted == null ? null : submitted.toString(), seconds,
                rs.getObject("xp", Integer.class), rs.getObject("coins", Integer.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    public record ClassActivity(String classId, String from, String to, List<ActivityStudent> students, List<ActivityRow> rows,
            boolean truncated) {
    }

    public record ActivityStudent(String id, String studentCode, String fullName, int assignmentAttempts, int practiceAttempts,
            int seasonXp, int coins, String lastActiveAt) {
    }

    public record ActivityRow(String attemptId, String studentId, String kind, String assignmentId, String quizId, String title, Integer part,
            int attemptNumber, Double score, Double maxScore, Double percent, String startedAt, String submittedAt,
            Integer durationSeconds, Integer xp, Integer coins) {
    }
}
