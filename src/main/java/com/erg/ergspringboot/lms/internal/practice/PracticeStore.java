package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Reads shared by the teacher and the student side of practice assignments. Runs inside the caller's tenant transaction. */
@Component
class PracticeStore {

    /** A student is a recipient through the primary class or an ENROLLED row, as for quiz assignments ({@code s} and {@code a} aliases). */
    static final String MEMBER_SQL = """
            (a.class_id = s.academic_class_id
             or exists (select 1 from lms_student_enrollments e
                        where e.tenant_id = s.tenant_id and e.student_id = s.id and e.class_id = a.class_id
                          and upper(e.status) = 'ENROLLED'))
            """;

    private final JdbcTemplate jdbc;

    PracticeStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Head(String id, String classId, String examId, String title, String kind, Instant openAt, Instant dueAt, Instant closedAt,
                String assignedBy) {
        boolean testing() {
            return "testing".equals(kind);
        }
    }

    /**
     * Hand-ins of one student on one assignment. "Latest" is the newest by arrival; "best" the highest score (newest on a tie).
     * {@code grants} counts the retakes a teacher gave, so a testing assignment allows {@code 1 + grants} hand-ins.
     */
    record Stats(int count, int best, int latest, boolean bestPassed, boolean latestPassed, boolean bestLate, boolean latestLate,
                 Instant lastAt, int grants) {
        boolean retakeGranted() {
            return grants > 0 && count < 1 + grants;
        }
    }

    Head head(String tenantId, String id) {
        List<Head> rows = jdbc.query("""
                select id, class_id, exam_id, title, kind, open_at, due_at, closed_at, assigned_by
                from lms_practice_assignments where tenant_id = ? and id = ? and deleted_at is null
                """, (rs, i) -> new Head(rs.getString("id"), rs.getString("class_id"), rs.getString("exam_id"), rs.getString("title"), rs.getString("kind"),
                instant(rs.getTimestamp("open_at")), instant(rs.getTimestamp("due_at")), instant(rs.getTimestamp("closed_at")),
                rs.getString("assigned_by")), tenantId, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("practice assignment not found");
        return rows.getFirst();
    }

    /** Per student id; {@code studentId} null reads the whole assignment. */
    Map<String, Stats> stats(String tenantId, String assignmentId, String studentId) {
        Map<String, Stats> result = new LinkedHashMap<>();
        String only = studentId == null ? "" : studentId;
        jdbc.query("""
                select t.student_id, count(*) as n, max(t.score) as best, max(t.created_at) as last_at,
                       (array_agg(t.score order by t.created_at desc, t.id desc))[1] as latest,
                       (array_agg(t.passed order by t.created_at desc, t.id desc))[1] as latest_passed,
                       (array_agg(t.late order by t.created_at desc, t.id desc))[1] as latest_late,
                       (array_agg(t.passed order by t.score desc, t.created_at desc, t.id desc))[1] as best_passed,
                       (array_agg(t.late order by t.score desc, t.created_at desc, t.id desc))[1] as best_late,
                       (select count(*) from lms_practice_retake_grants g
                         where g.tenant_id = ? and g.assignment_id = ? and g.student_id = t.student_id) as grants
                from lms_practice_attempts t
                where t.tenant_id = ? and t.assignment_id = ? and (? = '' or t.student_id = ?)
                group by t.student_id
                """, rs -> {
            result.put(rs.getString("student_id"), new Stats(rs.getInt("n"), rs.getInt("best"), rs.getInt("latest"),
                    rs.getBoolean("best_passed"), rs.getBoolean("latest_passed"), rs.getBoolean("best_late"),
                    rs.getBoolean("latest_late"), instant(rs.getTimestamp("last_at")), rs.getInt("grants")));
        }, tenantId, assignmentId, tenantId, assignmentId, only, only);
        return result;
    }

    /** One hand-in or one retake at a time per student of an assignment (released at commit). */
    void lock(String tenantId, String assignmentId, String studentId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { },
                "lms-practice-attempt:" + tenantId + ":" + assignmentId + ":" + studentId);
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    static String iso(Instant value) {
        return value == null ? null : value.toString();
    }

    /** ISO-8601 with an offset or {@code Z}; null or blank is "not given". */
    static Instant parseInstant(String value, String field) {
        if (value == null || value.isBlank()) return null;
        try {
            return OffsetDateTime.parse(value.trim()).toInstant();
        } catch (DateTimeParseException invalid) {
            throw new BadRequestException(field + " must be an ISO-8601 time with an offset, e.g. 2027-01-15T08:00:00+07:00");
        }
    }

    static String text(String value, String field, int max) {
        if (value == null || value.isBlank()) throw new BadRequestException(field + " is required");
        String trimmed = value.trim();
        if (trimmed.length() > max) throw new BadRequestException(field + " must be at most " + max + " characters");
        return trimmed;
    }

    static int range(Integer value, int min, int max, String field) {
        if (value == null || value < min || value > max) {
            throw new BadRequestException(field + " must be between " + min + " and " + max);
        }
        return value;
    }
}
