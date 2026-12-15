package com.erg.ergspringboot.lms.persistence.projection;

import java.time.OffsetDateTime;

public record StudentRosterProjection(
        String id,
        String schoolId,
        String academicClassId,
        String studentCode,
        String fullName,
        String username,
        String authUserId,
        String email,
        String status,
        OffsetDateTime updatedAt,
        String currentAssignmentTitle,
        String currentAttemptStatus,
        // The teacher's "Khoá tài khoản" (BUG-112), so the score sheet shows it after a reload.
        boolean loginDisabled
) {
    public StudentRosterProjection(String id, String schoolId, String academicClassId, String studentCode, String fullName,
                                   String username, String authUserId, String email, String status, OffsetDateTime updatedAt) {
        this(id, schoolId, academicClassId, studentCode, fullName, username, authUserId, email, status, updatedAt, null, null, false);
    }

    public StudentRosterProjection(String id, String schoolId, String academicClassId, String studentCode, String fullName,
                                   String username, String authUserId, String email, String status, OffsetDateTime updatedAt,
                                   String currentAssignmentTitle, String currentAttemptStatus) {
        this(id, schoolId, academicClassId, studentCode, fullName, username, authUserId, email, status, updatedAt,
                currentAssignmentTitle, currentAttemptStatus, false);
    }
}
