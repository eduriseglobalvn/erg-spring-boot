package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.platform.security.AuthenticatedTenant;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The timing of the caller's own attempt, for the moment the clock on screen ends. Reading only: unlike a start it
 * never closes an overdue attempt, opens another or counts as the student being there.
 */
@Service
public class AttemptTimingQuery {

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final Clock clock;
    private final AttemptDeadlinePolicy deadlines = new AttemptDeadlinePolicy(Duration.ZERO);

    public AttemptTimingQuery(AttemptRepository attempts, LmsAssignmentAccessPolicy policy, Clock clock) {
        this.attempts = attempts;
        this.policy = policy;
        this.clock = clock;
    }

    /** Same names and values as the resume answer; {@code currentDurationMinutes} 0 = none of its own. */
    public record AttemptTimingResponse(OffsetDateTime deadlineAt, int currentDurationMinutes, OffsetDateTime serverTime,
            String status) {
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public AttemptTimingResponse timing(String attemptId, UserAccessContext access) {
        String tenant = AuthenticatedTenant.require(access.tenantId());
        // Someone else's attempt answers like a missing one.
        Attempt attempt = attempts.findByTenantIdAndId(tenant, attemptId)
                .filter(found -> policy.isOwner(found, access))
                .orElseThrow(() -> new ResourceNotFoundException("attempt not found"));
        // Self-practice has no assignment and so no deadline of its own.
        Assignment assignment = attempt.getAssignmentId() == null ? new Assignment() : policy.assignment(tenant, attempt.getAssignmentId());
        return new AttemptTimingResponse(deadlines.effectiveDeadline(attempt, assignment),
                Objects.requireNonNullElse(assignment.getMaxDurationMinutes(), 0),
                OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC), attempt.getStatus());
    }
}
