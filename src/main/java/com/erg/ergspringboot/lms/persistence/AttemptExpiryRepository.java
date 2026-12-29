package com.erg.ergspringboot.lms.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Candidates for the expired-attempt sweep (P2-5); kept apart so AttemptRepository does not grow. */
public interface AttemptExpiryRepository extends Repository<Attempt, String> {

    interface ExpiredAttemptRef {
        String getTenantId();

        String getId();
    }

    /**
     * In-progress attempts whose live assignment deadline (due date or start + duration) is before
     * {@code cutoff}. The caller re-checks the frozen snapshot deadline and the grace before closing.
     */
    // shortcut: uses the live assignment deadline as the coarse filter, so an attempt whose snapshot deadline is
    // later than the live one is re-checked each run; add a snapshot deadline column if that set ever grows.
    @Query(value = """
            select a.tenant_id as tenantId, a.id as id
            from lms_attempts a
            join lms_assignments s on s.tenant_id = a.tenant_id and s.id = a.assignment_id
            where lower(a.status) = 'in_progress'
              and ((s.due_at is not null and s.due_at < :cutoff)
                or (s.max_duration_minutes > 0 and a.started_at is not null
                    and a.started_at + make_interval(mins => s.max_duration_minutes) < :cutoff))
            order by a.started_at
            limit :limit
            """, nativeQuery = true)
    List<ExpiredAttemptRef> findExpiredCandidates(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);

    /**
     * The teacher ended the assignment: moves the frozen deadline of its running attempts to {@code endedAt}. SQL and no
     * version bump, so an autosave at the same moment (it writes other columns) neither fails nor undoes it.
     */
    // shortcut: a start that commits in the same instant keeps the old deadline; lock the assignment row if that is seen.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            update lms_attempts
            set policy_snapshot = (case when jsonb_typeof(policy_snapshot) = 'object' then policy_snapshot
                                        else cast('{}' as jsonb) end)
                || jsonb_build_object('deadlineAt', cast(:endedAt as text), 'endedByTeacher', true)
            where tenant_id = :tenantId and assignment_id = :assignmentId and lower(status) = 'in_progress'
            """, nativeQuery = true)
    int endRunningAttempts(@Param("tenantId") String tenantId, @Param("assignmentId") String assignmentId,
            @Param("endedAt") String endedAt);
}
