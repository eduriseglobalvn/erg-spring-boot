package com.erg.ergspringboot.lms.internal.monitoring;

import com.erg.ergspringboot.lms.LmsStatePolicy;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The SQL of "Giám sát đào tạo". Work belongs to the week of its due date (its creation date without one). A score is the
 * attempt that counts everywhere else: the best one of an exercise, the latest one of a test (see BestHandedInAttempt).
 */
@Component
class TrainingMonitorReader {

    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int FETCH_SIZE = 5_000;

    record School(String id, String name, String district, String type) {}

    record SchoolClass(String id, String name, String schoolId, boolean withTeacher) {}

    record Roll(String id, String name, String schoolId, String classId, boolean left, LocalDate joinedOn, LocalDate leftOn,
                String loginId) {}

    /** One assignment; {@code dueAt} in epoch milliseconds, {@code week} counted from the start of the scope. */
    record Due(String id, boolean test, Long dueAt, String classId, boolean wholeClass, String topic, int week) {}

    /** One student on one topic; {@code percent} null when nothing handed in has a score. */
    record StudentTopic(String studentId, String key, String name, boolean done, Double percent) {}

    record LogEntry(String classId, String subjectId, int planned, int reached) {}

    record Sitting(String studentId, OffsetDateTime from, OffsetDateTime to, boolean open) {}

    /** The tenant, the schools (null = all) and the days read, both inclusive. */
    record Scope(String tenantId, Collection<String> schoolIds, LocalDate from, LocalDate to) {
        MapSqlParameterSource params() {
            return new MapSqlParameterSource("t", tenantId)
                    .addValue("all", schoolIds == null)
                    .addValue("schools", schoolIds == null || schoolIds.isEmpty() ? List.of("__none__") : schoolIds)
                    .addValue("monday", from)
                    .addValue("from", from.atStartOfDay(VIETNAM_ZONE).toOffsetDateTime())
                    .addValue("to", to.plusDays(1).atStartOfDay(VIETNAM_ZONE).toOffsetDateTime())
                    .addValue("lastDay", to)
                    .addValue("open", LmsStatePolicy.visibleAssignmentStates())
                    .addValue("handed", LmsStatePolicy.completedAttemptStates());
        }
    }

    private static final String ON_ROLL = "not s.preview and upper(coalesce(s.status, '')) not in ('ARCHIVED', 'INACTIVE', 'PENDING_APPROVAL')";

    private final NamedParameterJdbcTemplate jdbc;

    TrainingMonitorReader(JdbcTemplate jdbc) {
        JdbcTemplate streaming = new JdbcTemplate(Objects.requireNonNull(jdbc.getDataSource()));
        streaming.setFetchSize(FETCH_SIZE);
        this.jdbc = new NamedParameterJdbcTemplate(streaming);
    }

    List<School> schools(Scope scope) {
        return jdbc.query("""
                select unit.id, unit.name, profile.district, profile.school_type
                from education_units unit
                join school_operational_profiles profile on profile.school_id = unit.id and profile.tenant_id = :t
                where unit.tenant_id = :t and upper(profile.onboarding_status) <> 'ARCHIVED' and (:all or unit.id in (:schools))
                order by unit.name
                """, scope.params(), (rs, n) -> new School(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    /** The classes of each school's current year (every year when none is set), as in the school list. */
    List<SchoolClass> classes(Scope scope) {
        return jdbc.query("""
                select class.id, class.name, class.school_id,
                       nullif(trim(class.homeroom_teacher_id), '') is not null or exists (
                           select 1 from class_teachers ct where ct.tenant_id = :t and ct.academic_class_id = class.id)
                from academic_classes class
                join school_operational_profiles profile on profile.school_id = class.school_id and profile.tenant_id = :t
                left join school_academic_years year on year.id = profile.current_academic_year_id
                where class.tenant_id = :t and lower(coalesce(class.status, '')) <> 'archived'
                  and (:all or class.school_id in (:schools))
                  and (year.id is null or translate(replace(coalesce(class.academic_year, ''), ' ', ''), '‐‑‒–—―−', '-------')
                                          = year.start_year || '-' || year.end_year)
                order by class.name
                """, scope.params(), (rs, n) -> new SchoolClass(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)));
    }

    /**
     * Everyone on the roll, plus who left inside the window. No column holds the day a student left, so it is the day the
     * row last changed: a student edited after leaving shows the later day.
     */
    List<Roll> roll(Scope scope) {
        return jdbc.query("""
                select s.id, s.full_name, s.school_id, s.academic_class_id, upper(coalesce(s.status, '')) = 'ARCHIVED',
                       (coalesce(s.enrollment_date, s.created_at) at time zone 'Asia/Ho_Chi_Minh')::date,
                       (s.updated_at at time zone 'Asia/Ho_Chi_Minh')::date, s.auth_user_id
                from lms_students s
                where s.tenant_id = :t and (:all or s.school_id in (:schools))
                  and ((%s) or (not s.preview and upper(s.status) = 'ARCHIVED' and s.updated_at >= :from))
                """.formatted(ON_ROLL), scope.params(), (rs, n) -> new Roll(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getBoolean(5), rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class),
                rs.getString(8)));
    }

    /** Assignments due in the window; for a list of schools, the class assignments of those schools and every other kind. */
    List<Due> due(Scope scope) {
        return jdbc.query("""
                select a.id, a.kind = 'testing', extract(epoch from a.due_at) * 1000, a.academic_class_id,
                       lower(coalesce(a.recipient_mode, 'class')) = 'class', topic.name,
                       ((coalesce(a.due_at, a.created_at) at time zone 'Asia/Ho_Chi_Minh')::date - cast(:monday as date)) / 7
                from lms_assignments a
                left join lms_quizzes q on q.tenant_id = a.tenant_id and q.id = a.quiz_id
                left join curriculum_topics topic on topic.tenant_id = a.tenant_id and topic.id = q.category_id
                where a.tenant_id = :t and lower(a.status) in (:open)
                  and coalesce(a.due_at, a.created_at) >= :from and coalesce(a.due_at, a.created_at) < :to
                  and (:all or lower(coalesce(a.recipient_mode, 'class')) <> 'class' or a.academic_class_id in (
                      select id from academic_classes where tenant_id = :t and school_id in (:schools)))
                """, scope.params(), (rs, n) -> {
            long dueAt = rs.getLong(3);
            return new Due(rs.getString(1), rs.getBoolean(2), rs.wasNull() ? null : dueAt, rs.getString(4), rs.getBoolean(5),
                    rs.getString(6), rs.getInt(7));
        });
    }

    /** Feeds the hand-ins and the recipients of {@code due} to the ledger, for the students of the scope. */
    void work(Scope scope, List<Due> due, List<Roll> roll, WorkLedger ledger) {
        if (due.isEmpty()) return;
        MapSqlParameterSource params = scope.params()
                .addValue("due", due.stream().map(Due::id).toArray(String[]::new))
                .addValue("classWork", due.stream().filter(Due::wholeClass).map(Due::id).toArray(String[]::new))
                .addValue("students", scope.schoolIds() == null ? new String[0]
                        : roll.stream().flatMap(s -> Stream.of(s.id(), s.loginId())).filter(Objects::nonNull).toArray(String[]::new));
        each("""
                select t.assignment_id, t.student_id, coalesce(extract(epoch from t.submitted_at) * 1000, 0), t.percent
                from lms_attempts t
                where t.tenant_id = :t and t.assignment_id = any(:due) and lower(t.status) in (:handed)
                  and (:all or t.student_id = any(:students))
                """, params, rs -> {
            double percent = rs.getDouble(4);
            ledger.handedIn(rs.getString(1), rs.getString(2), rs.getLong(3), rs.wasNull() ? null : percent);
        });
        each("""
                select r.assignment_id, r.student_id from assignment_recipients r
                where r.tenant_id = :t and r.assignment_id = any(:due)
                  and (:all or r.assignment_id = any(:classWork) or r.student_id = any(:students))
                """, params, rs -> ledger.givenTo(rs.getString(1), rs.getString(2)));
    }

    void attendance(Scope scope, Map<String, StudentSigns> signs) {
        each("""
                select r.student_id, (r.attendance_date - cast(:monday as date)) / 7, count(*),
                       count(*) filter (where r.status = 'EXCUSED'), count(*) filter (where r.status = 'ABSENT')
                from lms_attendance_records r
                where r.tenant_id = :t and r.attendance_date between :monday and :lastDay
                  and (:all or r.student_id in (select id from lms_students where tenant_id = :t and school_id in (:schools)))
                group by 1, 2
                """, scope, rs -> {
            StudentSigns s = signs.get(rs.getString(1));
            if (s == null) return;
            int w = rs.getInt(2);
            s.turns[w] = rs.getInt(3);
            s.excused[w] = rs.getInt(4);
            s.absent[w] = rs.getInt(5);
        });
    }

    /** "event#period" of every confirmed class-log period of the window, with whether it was confirmed late. */
    Map<String, Boolean> confirmedLessons(Scope scope) {
        Map<String, Boolean> late = new HashMap<>();
        each("""
                select event_id || '#' || period_no, late from lms_lesson_log_entries
                where tenant_id = :t and lesson_date between :monday and :lastDay and status = 'CONFIRMED'
                """, scope, rs -> late.put(rs.getString(1), rs.getBoolean(2)));
        return late;
    }

    /** "class|subject|day|period" of every period with attendance. */
    Set<String> attendedLessons(Scope scope) {
        Set<String> keys = new HashSet<>();
        each("""
                select distinct class_id || '|' || subject_id || '|' || attendance_date || '|' || lesson_index
                from lms_attendance_records where tenant_id = :t and attendance_date between :monday and :lastDay
                """, scope, rs -> keys.add(rs.getString(1)));
        return keys;
    }

    /** The latest confirmed period of every class and subject: where the plan stood and where the class was. */
    List<LogEntry> latestLog(Scope scope) {
        return jdbc.query("""
                select distinct on (class_id, subject_id) class_id, subject_id, ppct_period,
                       greatest(actual_period, coalesce((select max(cast(trim(x) as integer))
                           from unnest(string_to_array(nullif(trim(extra_periods), ''), ',')) x), 0))
                from lms_lesson_log_entries
                where tenant_id = :t and lesson_date between :monday and :lastDay and status = 'CONFIRMED'
                order by class_id, subject_id, lesson_date desc, period_no desc
                """, scope.params(), (rs, n) -> new LogEntry(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4)));
    }

    /** Assignments handed out in the window by class; a group assignment counts for every class it reached. */
    Map<String, Integer> assignmentsByClass(Scope scope) {
        return counts("""
                select class_id, count(*) from (
                    select a.id, a.academic_class_id as class_id from lms_assignments a
                    where a.tenant_id = :t and lower(a.status) in (:open) and a.created_at >= :from and a.created_at < :to
                      and lower(coalesce(a.recipient_mode, 'class')) = 'class'
                    union
                    select a.id, r.class_id from lms_assignments a
                    join assignment_recipients r on r.tenant_id = :t and r.assignment_id = a.id
                    where a.tenant_id = :t and lower(a.status) in (:open) and a.created_at >= :from and a.created_at < :to
                      and r.class_id is not null) given
                group by class_id
                """, scope);
    }

    Map<String, Integer> openQuestionsByClass(Scope scope) {
        return counts("""
                select academic_class_id, count(*) from student_question_threads
                where tenant_id = :t and status = 'OPEN' group by academic_class_id
                """, scope);
    }

    /** Rank of each student in the running season; students still in placement have none. */
    Map<String, String> tiers(Scope scope) {
        Map<String, String> tiers = new HashMap<>();
        each("""
                select student_id, tier_key from student_rank
                where tenant_id = :t and tier_key is not null
                  and season_key = (select season_key from student_rank where tenant_id = :t order by updated_at desc limit 1)
                """, scope, rs -> tiers.put(rs.getString(1), rs.getString(2)));
        return tiers;
    }

    /** Teachers in charge of each class. */
    Map<String, Set<String>> classesByTeacher(Scope scope) {
        Map<String, Set<String>> classes = new HashMap<>();
        each("select teacher_user_id, academic_class_id from class_teachers where tenant_id = :t", scope,
                rs -> classes.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getString(2)));
        return classes;
    }

    /** Attempts opened since the start of the day {@code from}. */
    List<Sitting> sittings(Scope scope) {
        return jdbc.query("""
                select s.id, t.started_at, coalesce(t.submitted_at, t.last_active_at, t.started_at), lower(t.status) = 'in_progress'
                from lms_attempts t
                join lms_students s on s.tenant_id = :t and (s.id = t.student_id or s.auth_user_id = t.student_id)
                where t.tenant_id = :t and t.started_at >= :from and not s.preview and (:all or s.school_id in (:schools))
                """, scope.params(), (rs, n) -> new Sitting(rs.getString(1), rs.getObject(2, OffsetDateTime.class),
                rs.getObject(3, OffsetDateTime.class), rs.getBoolean(4)));
    }

    private Map<String, Integer> counts(String sql, Scope scope) {
        Map<String, Integer> result = new HashMap<>();
        each(sql, scope, rs -> result.put(rs.getString(1), rs.getInt(2)));
        return result;
    }

    @FunctionalInterface
    private interface Row {
        void read(ResultSet rs) throws SQLException;
    }

    private void each(String sql, Scope scope, Row row) {
        each(sql, scope.params(), row);
    }

    private void each(String sql, MapSqlParameterSource params, Row row) {
        RowCallbackHandler handler = row::read;
        jdbc.query(sql, params, handler);
    }
}
