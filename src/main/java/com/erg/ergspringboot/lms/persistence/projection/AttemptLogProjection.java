package com.erg.ergspringboot.lms.persistence.projection;

import java.time.OffsetDateTime;

/** One handed-in attempt of a student on an assignment, oldest first, for the attempt log. */
public record AttemptLogProjection(
        String id,
        OffsetDateTime startedAt,
        OffsetDateTime submittedAt,
        OffsetDateTime updatedAt,
        Double score,
        Double maxScore,
        Double percent,
        Integer totalQuestions,
        /** Correct answers from the normalized answer rows; null when the attempt has none. */
        Long correctCount
) {
}
