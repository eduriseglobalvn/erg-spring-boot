package com.erg.ergspringboot.lms.persistence;

/**
 * JPQL filter that keeps only a student's best handed-in attempt per assignment: highest percent, then the newest
 * (update, then id). It is the score that counts since 02/12/2026 (training: best of many; testing: the only one), and
 * replaced {@link LatestHandedInAttempt} for averages. Expects the attempt alias {@code attempt}.
 */
final class BestHandedInAttempt {
    static final String OF_ATTEMPT = """
            and not exists (select better.id from Attempt better
                where better.tenantId = attempt.tenantId and better.assignmentId = attempt.assignmentId
                  and better.studentId = attempt.studentId and lower(better.status) in :completedStates
                  and (coalesce(better.percent, -1) > coalesce(attempt.percent, -1)
                    or (coalesce(better.percent, -1) = coalesce(attempt.percent, -1)
                      and (better.updatedAt > attempt.updatedAt or (better.updatedAt = attempt.updatedAt and better.id > attempt.id)))))
            """;

    private BestHandedInAttempt() {
    }
}
