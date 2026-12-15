package com.erg.ergspringboot.common.response.lms;

import java.time.OffsetDateTime;
import java.util.List;

/** Stable response shapes for operational directory mutations. */
public final class LmsOperationalResponses {
    private LmsOperationalResponses() {}

    public record ClassResponse(String id, String tenantId, String schoolId, String name, String grade,
                                String academicYear, String homeroomTeacherId, String status,
                                long version, OffsetDateTime updatedAt) {}

    /**
     * assignments: one row per (class, teacher) of the school; candidates: active teacher accounts of the tenant;
     * teacherSchools: every school a teacher is in charge of classes in, among the schools the caller may see.
     */
    public record SchoolClassTeachers(List<ClassTeacherAssignment> assignments, List<TeacherCandidate> candidates,
                                      List<TeacherSchool> teacherSchools) {}

    public record TeacherSchool(String teacherUserId, String schoolId, String schoolName, List<String> classNames) {}

    public record ClassTeacherAssignment(String classId, String teacherUserId, String teacherName) {}

    public record TeacherCandidate(String id, String fullName, String email) {}

    /** The new password is shown once, to the staff member who reissued it; it is never stored in clear. */
    public record StudentCredentialResetResponse(String studentId, String username, String password) {}

    /** Temporary login lockout after repeated wrong passwords; lockedUntil is null when not locked. */
    public record StudentLoginLockResponse(String studentId, boolean locked, OffsetDateTime lockedUntil, boolean disabled) {}

    /** A student's device: ACTIVE holds a slot, IDLE gives it up on the next new login, PENDING/APPROVED wait for one. */
    public record StudentDeviceResponse(String deviceId, String deviceName, String status, OffsetDateTime lastActiveAt) {}

    public record StudentDevicesResponse(String studentId, int limit, List<StudentDeviceResponse> devices) {}

    public record StudentResponse(String id, String tenantId, String schoolId, String academicClassId,
                                   String studentCode, String fullName, String username, String authUserId,
                                   String email, String gender, OffsetDateTime birthday, String phone,
                                   String address, String parentName, String parentPhone, String parentEmail,
                                   String parentRelationship, OffsetDateTime enrollmentDate, String note,
                                   String status, long version, OffsetDateTime updatedAt) {}

    public record EnrollmentResponse(String id, String tenantId, String schoolId, String studentId,
                                     String classId, String academicYear, String status, long version,
                                     boolean replayed, OffsetDateTime updatedAt) {}

    public record BulkEnrollmentResponse(String idempotencyKey, int requested, int enrolled,
                                         int replayed, List<EnrollmentResponse> items) {}

    public record BulkStudentImportResponse(String idempotencyKey, int requested, int created,
                                            int replayed, List<StudentResponse> items,
                                            /** Rows already on the roster and returned untouched, so the caller issues no new password for them. */
                                            List<String> replayedStudentIds) {}
}
