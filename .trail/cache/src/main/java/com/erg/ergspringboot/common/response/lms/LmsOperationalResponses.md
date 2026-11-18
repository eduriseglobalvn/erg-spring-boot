# src/main/java/com/erg/ergspringboot/common/response/lms/LmsOperationalResponses.java

- LmsOperationalResponses · class · L7-L33 — public final class LmsOperationalResponses
- LmsOperationalResponses · method · L8-L8 — private LmsOperationalResponses()
- ClassResponse · struct · L10-L12 — public record ClassResponse(String id, String tenantId, String schoolId, String name, String grade, String academicYear, String homeroomTeacherId, String status, long version, OffsetDateTime updatedAt)
- StudentResponse · struct · L14-L19 — public record StudentResponse(String id, String tenantId, String schoolId, String academicClassId, String studentCode, String fullName, String username, String authUserId, String email, String gender, OffsetDateTime birthday, String phone, String address, String parentName, String parentPhone, String parentEmail, String parentRelationship, OffsetDateTime enrollmentDate, String note, String status, long version, OffsetDateTime updatedAt)
- SubjectResponse · struct · L21-L22 — public record SubjectResponse(String id, String tenantId, String schoolId, String name, String code, String status, long version, OffsetDateTime updatedAt)
- EnrollmentResponse · struct · L24-L26 — public record EnrollmentResponse(String id, String tenantId, String schoolId, String studentId, String classId, String academicYear, String status, long version, boolean replayed, OffsetDateTime updatedAt)
- BulkEnrollmentResponse · struct · L28-L29 — public record BulkEnrollmentResponse(String idempotencyKey, int requested, int enrolled, int replayed, List<EnrollmentResponse> items)
- BulkStudentImportResponse · struct · L31-L32 — public record BulkStudentImportResponse(String idempotencyKey, int requested, int created, int replayed, List<StudentResponse> items)
