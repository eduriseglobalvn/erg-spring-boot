package com.erg.ergspringboot.lms;

import java.time.OffsetDateTime;

/**
 * Published inside the grading transaction when a manual grade leaves no answer awaiting review: the attempt's score is
 * final now. Listeners run after commit; delivery is at-least-once.
 */
public record LmsAttemptGraded(
        String eventId,
        String tenantId,
        String attemptId,
        String assignmentId,
        String studentId,
        OffsetDateTime submittedAt
) {
}
