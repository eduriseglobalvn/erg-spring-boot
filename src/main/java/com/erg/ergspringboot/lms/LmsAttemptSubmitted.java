package com.erg.ergspringboot.lms;

import java.time.OffsetDateTime;

/**
 * Published inside the submit transaction; listeners run after commit. Delivery is at-least-once.
 * {@code status} is the post-submit attempt state, so {@code needs_review} marks a score that is not final yet.
 * {@code late} is true when the attempt was submitted after the assignment due time; publications stored before the
 * field existed deserialize it as false.
 */
public record LmsAttemptSubmitted(
        String eventId,
        String tenantId,
        String attemptId,
        String assignmentId,
        String studentId,
        String status,
        double score,
        double maxScore,
        boolean passed,
        OffsetDateTime occurredAt,
        boolean late
) {
}
