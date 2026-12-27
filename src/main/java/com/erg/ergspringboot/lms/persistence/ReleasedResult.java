package com.erg.ergspringboot.lms.persistence;

/**
 * JPQL filter for figures shown to the learner: assigned work only (no Tự ôn), and a Kiểm tra only once its result is
 * released, the rule of {@code LmsResultRelease}. Expects the aliases {@code attempt} and {@code assignment}.
 * Compile-time constant, as {@code @Query} needs.
 */
final class ReleasedResult {
    static final String OF_ASSIGNED_ATTEMPT = """
            and attempt.assignmentId is not null
            and (assignment.id is null or assignment.kind is null or assignment.kind <> 'testing'
                or coalesce(assignment.dueAt, assignment.startAt + nullif(assignment.maxDurationMinutes, 0) minute) is null
                or coalesce(assignment.dueAt, assignment.startAt + nullif(assignment.maxDurationMinutes, 0) minute)
                    <= offset datetime - 90 second)
            """;

    private ReleasedResult() {
    }
}
