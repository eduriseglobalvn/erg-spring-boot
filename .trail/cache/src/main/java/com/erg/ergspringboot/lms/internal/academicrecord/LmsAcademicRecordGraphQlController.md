# src/main/java/com/erg/ergspringboot/lms/internal/academicrecord/LmsAcademicRecordGraphQlController.java

- LmsAcademicRecordGraphQlController · class · L16-L94 — @Controller public class LmsAcademicRecordGraphQlController
- LmsAcademicRecordGraphQlController · method · L21-L24 — public LmsAcademicRecordGraphQlController(LmsAcademicRecordOperations records, GraphQlAccessSupport access)
- attendanceWorkspace · method · L26-L34 — @SchemaMapping(typeName = "LmsQuery", field = "attendanceWorkspace") public AttendanceWorkspaceResponse attendanceWorkspace(@Argument AttendanceWorkspaceInput input)
- gradebookWorkspace · method · L36-L41 — @SchemaMapping(typeName = "LmsQuery", field = "gradebookWorkspace") public GradebookWorkspaceResponse gradebookWorkspace(@Argument GradebookWorkspaceInput input)
- upsertAttendance · method · L43-L51 — @SchemaMapping(typeName = "Mutation", field = "upsertAttendance") public AttendanceRecordResponse upsertAttendance(@Argument UpsertAttendanceInput input)
- upsertGradebookScore · method · L53-L62 — @SchemaMapping(typeName = "Mutation", field = "upsertGradebookScore") public GradebookScoreResponse upsertGradebookScore(@Argument UpsertGradebookScoreInput input)
- principal · method · L64-L68 — private ErgPrincipal principal(String... permissions)
- AttendanceWorkspaceInput · struct · L70-L71 — public record AttendanceWorkspaceInput(String tenantId, String classId, String schoolId, String subjectId, String from, String to)
- GradebookWorkspaceInput · struct · L72-L72 — public record GradebookWorkspaceInput(String tenantId, String classId, String schoolId, String subjectId)
- UpsertAttendanceInput · struct · L73-L82 — public record UpsertAttendanceInput(String tenantId, String classId, String schoolId, String studentId, String subjectId, String attendanceDate, int lessonIndex, String status, Integer expectedVersion, String operationId, String idempotencyKey)
- UpsertAttendanceInput · method · L76-L81 — public UpsertAttendanceInput(String tenantId, String classId, String schoolId, String studentId, String subjectId, String attendanceDate, int lessonIndex, String status, Integer expectedVersion)
- UpsertGradebookScoreInput · struct · L83-L93 — public record UpsertGradebookScoreInput(String tenantId, String classId, String schoolId, String studentId, String subjectId, String columnId, String label, BigDecimal maxScore, String kind, Integer position, BigDecimal score, Integer expectedVersion, String operationId, String idempotencyKey)
- UpsertGradebookScoreInput · method · L87-L92 — public UpsertGradebookScoreInput(String tenantId, String classId, String schoolId, String studentId, String subjectId, String columnId, String label, BigDecimal maxScore, String kind, Integer position, BigDecimal score, Integer expectedVersion)
