# src/main/java/com/erg/ergspringboot/lms/LmsAcademicRecordOperations.java

- LmsAcademicRecordOperations · interface · L7-L34 — public interface LmsAcademicRecordOperations
- attendanceWorkspace · method · L8-L8 — AttendanceWorkspaceResponse attendanceWorkspace(String tenantId, String classId, String subjectId, String from, String to);
- gradebookWorkspace · method · L9-L9 — GradebookWorkspaceResponse gradebookWorkspace(String tenantId, String classId, String subjectId);
- upsertAttendance · method · L10-L10 — AttendanceRecordResponse upsertAttendance(AttendanceCommand command);
- upsertGradebookScore · method · L11-L11 — GradebookScoreResponse upsertGradebookScore(GradebookScoreCommand command);
- AttendanceCommand · struct · L13-L22 — record AttendanceCommand(String tenantId, String actorUserId, String classId, String studentId, String subjectId, String attendanceDate, int lessonIndex, String status, Integer expectedVersion, String operationId, String idempotencyKey)
- AttendanceCommand · method · L16-L21 — public AttendanceCommand(String tenantId, String actorUserId, String classId, String studentId, String subjectId, String attendanceDate, int lessonIndex, String status, Integer expectedVersion)
- GradebookScoreCommand · struct · L23-L33 — record GradebookScoreCommand(String tenantId, String actorUserId, String classId, String studentId, String subjectId, String columnId, String label, BigDecimal maxScore, String kind, int position, BigDecimal score, Integer expectedVersion, String operationId, String idempotencyKey)
- GradebookScoreCommand · method · L27-L32 — public GradebookScoreCommand(String tenantId, String actorUserId, String classId, String studentId, String subjectId, String columnId, String label, BigDecimal maxScore, String kind, int position, BigDecimal score, Integer expectedVersion)
