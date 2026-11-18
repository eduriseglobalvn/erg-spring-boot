# src/main/java/com/erg/ergspringboot/lms/LmsAcademicRecordResponses.java

- LmsAcademicRecordResponses · class · L7-L56 — public final class LmsAcademicRecordResponses
- LmsAcademicRecordResponses · method · L8-L8 — private LmsAcademicRecordResponses()
- AttendanceWorkspaceResponse · struct · L10-L17 — public record AttendanceWorkspaceResponse( String tenantId, String classId, String subjectId, String from, String to, List<AttendanceRecordResponse> records )
- AttendanceRecordResponse · struct · L19-L28 — public record AttendanceRecordResponse( String id, String studentId, String subjectId, String attendanceDate, int lessonIndex, String status, int version, OffsetDateTime updatedAt )
- GradebookWorkspaceResponse · struct · L30-L36 — public record GradebookWorkspaceResponse( String tenantId, String classId, String subjectId, List<GradebookColumnResponse> columns, List<GradebookScoreResponse> scores )
- GradebookColumnResponse · struct · L38-L46 — public record GradebookColumnResponse( String id, String label, BigDecimal maxScore, String kind, int position, int version, OffsetDateTime updatedAt )
- GradebookScoreResponse · struct · L48-L55 — public record GradebookScoreResponse( String studentId, String columnId, BigDecimal score, BigDecimal maxScore, int version, OffsetDateTime updatedAt )
