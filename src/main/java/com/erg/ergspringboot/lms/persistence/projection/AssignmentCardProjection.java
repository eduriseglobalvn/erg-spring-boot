package com.erg.ergspringboot.lms.persistence.projection;

import java.time.OffsetDateTime;

public record AssignmentCardProjection(
        String id,
        String academicClassId,
        String quizId,
        String subjectId,
        OffsetDateTime dueAt,
        String status,
        String assignedBy,
        String recipientMode,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        String title,
        /** training or testing (owner rule 02/12/2026). */
        String kind,
        /** When students may start; null = open from creation. */
        OffsetDateTime startAt
) {
    public AssignmentCardProjection(String id, String academicClassId, String quizId, String subjectId, OffsetDateTime dueAt,
            String status, String assignedBy, String recipientMode, OffsetDateTime createdAt, OffsetDateTime updatedAt, String title) {
        this(id, academicClassId, quizId, subjectId, dueAt, status, assignedBy, recipientMode, createdAt, updatedAt, title, null, null);
    }

    public AssignmentCardProjection(String id, String academicClassId, String quizId, String subjectId, OffsetDateTime dueAt,
            String status, String assignedBy, String recipientMode, OffsetDateTime createdAt, OffsetDateTime updatedAt, String title,
            String kind) {
        this(id, academicClassId, quizId, subjectId, dueAt, status, assignedBy, recipientMode, createdAt, updatedAt, title, kind, null);
    }
}
