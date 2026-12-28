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
        boolean loginDisabled,
        // A teacher reported that the student left and the academic office has not decided yet.
        OffsetDateTime withdrawalRequestedAt,
        String withdrawalReason
) {
    public StudentRosterProjection(String id, String schoolId, String academicClassId, String studentCode, String fullName,
                                   String username, String authUserId, String email, String status, OffsetDateTime updatedAt) {
        this(id, schoolId, academicClassId, studentCode, fullName, username, authUserId, email, status, updatedAt, null, null, false, null, null);
    }

    public StudentRosterProjection(String id, String schoolId, String academicClassId, String studentCode, String fullName,
                                   String username, String authUserId, String email, String status, OffsetDateTime updatedAt,
                                   String currentAssignmentTitle, String currentAttemptStatus, boolean loginDisabled) {
        this(id, schoolId, academicClassId, studentCode, fullName, username, authUserId, email, status, updatedAt,
                currentAssignmentTitle, currentAttemptStatus, loginDisabled, null, null);
    }

    public StudentRosterProjection(String id, String schoolId, String academicClassId, String studentCode, String fullName,
                                   String username, String authUserId, String email, String status, OffsetDateTime updatedAt,
                                   String currentAssignmentTitle, String currentAttemptStatus) {
        this(id, schoolId, academicClassId, studentCode, fullName, username, authUserId, email, status, updatedAt,
                currentAssignmentTitle, currentAttemptStatus, false, null, null);
    }
}
