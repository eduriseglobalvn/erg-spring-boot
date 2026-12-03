package com.erg.ergspringboot.lms.persistence;

/**
 * JPQL filter that keeps only the handed-in attempt that counts per student and assignment. Training: the best (highest
 * percent, then the newest update, then id), the score that counts since 02/12/2026. Testing: the latest hand-in
 * (submit time, then id), so a retake a teacher grants replaces the earlier score. It replaced
 * {@link LatestHandedInAttempt} for averages. Expects the attempt alias {@code attempt}. Compile-time constant, as
 * {@code @Query} needs.
 */
final class BestHandedInAttempt {
    private static final String TESTING = """
             exists (select testing.id from Assignment testing
                    where testing.tenantId = attempt.tenantId and testing.id = attempt.assignmentId
                      and testing.kind = 'testing') """;

    static final String OF_ATTEMPT = """
            and not exists (select better.id from Attempt better
                where better.tenantId = attempt.tenantId and better.assignmentId = attempt.assignmentId
                  and better.studentId = attempt.studentId and lower(better.status) in :completedStates
                  and ((""" + TESTING + """
                      and ((attempt.submittedAt is null and better.submittedAt is not null)
                        or better.submittedAt > attempt.submittedAt
                        or ((better.submittedAt = attempt.submittedAt
                            or (better.submittedAt is null and attempt.submittedAt is null)) and better.id > attempt.id)))
                    or (not """ + " " + TESTING + """
                      and (coalesce(better.percent, -1) > coalesce(attempt.percent, -1)
                        or (coalesce(better.percent, -1) = coalesce(attempt.percent, -1)
                          and (better.updatedAt > attempt.updatedAt
                            or (better.updatedAt = attempt.updatedAt and better.id > attempt.id)))))))
            """;

    private BestHandedInAttempt() {
    }
}
