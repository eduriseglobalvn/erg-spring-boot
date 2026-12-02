package com.erg.ergspringboot.lms.internal.attempt;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Teacher actions of the live progress page: the last reminder per student ({@code lms_assignment_reminders}) and
 * granted retakes ({@code lms_attempt_grants}, append-only audit). Runs inside the caller's tenant transaction.
 */
@Component
public class LiveMonitorActionStore {

    /** Minimum gap between two reminders of the same student on the same assignment. */
    public static final long REMINDER_GAP_MINUTES = 10;

    private final JdbcTemplate jdbc;

    public LiveMonitorActionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Records a reminder unless the last one is under {@value #REMINDER_GAP_MINUTES} minutes old. One conditional
     * upsert, so two teachers clicking at once cannot both pass. True when this call may send it.
     */
    public boolean remind(String tenantId, String assignmentId, String studentId, String by, Instant now) {
        return jdbc.update("""
                insert into lms_assignment_reminders (tenant_id, assignment_id, student_id, reminded_by, reminded_at)
                values (?, ?, ?, ?, ?)
                on conflict (tenant_id, assignment_id, student_id) do update
                  set reminded_at = excluded.reminded_at, reminded_by = excluded.reminded_by
                  where lms_assignment_reminders.reminded_at <= excluded.reminded_at - make_interval(mins => ?)
                """, tenantId, assignmentId, studentId, by, Timestamp.from(now), (int) REMINDER_GAP_MINUTES) == 1;
    }

    /** Last reminder time per student id of the assignment. */
    public Map<String, Instant> reminders(String tenantId, String assignmentId) {
        Map<String, Instant> result = new LinkedHashMap<>();
        jdbc.query("select student_id, reminded_at from lms_assignment_reminders where tenant_id = ? and assignment_id = ?",
                rs -> {
                    result.put(rs.getString("student_id"), rs.getTimestamp("reminded_at").toInstant());
                }, tenantId, assignmentId);
        return result;
    }

    /** Appends one granted attempt (who and when); never updated, so the rows are the audit trail. */
    public void grant(String tenantId, String assignmentId, String studentId, String by, Instant now) {
        jdbc.update("insert into lms_attempt_grants (id, tenant_id, assignment_id, student_id, granted_by, granted_at) "
                        + "values (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), tenantId, assignmentId, studentId, by, Timestamp.from(now));
    }
}
