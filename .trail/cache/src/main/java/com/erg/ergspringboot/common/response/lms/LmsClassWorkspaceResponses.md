# src/main/java/com/erg/ergspringboot/common/response/lms/LmsClassWorkspaceResponses.java

- LmsClassWorkspaceResponses · class · L8-L80 — public final class LmsClassWorkspaceResponses
- LmsClassWorkspaceResponses · method · L10-L11 — private LmsClassWorkspaceResponses()
- ClassWorkspaceResponse · struct · L13-L21 — public record ClassWorkspaceResponse( String tenantId, ClassInfoResponse classInfo, ClassScoreSummaryResponse scoreSummary, ClassRiskSummaryResponse riskSummary, PageResponse<StudentRosterItemResponse> students, PageResponse<AssignmentSummaryItemResponse> assignments )
- ClassScoreSummaryResponse · struct · L23-L29 — public record ClassScoreSummaryResponse( int completedAttemptCount, int attemptedStudentCount, int averagePercent, int bestPercent )
- ClassRiskSummaryResponse · struct · L31-L36 — public record ClassRiskSummaryResponse( int missingOverdueStudentCount, int lowScoreStudentCount, int inactiveStudentCount )
- ClassInfoResponse · struct · L38-L50 — public record ClassInfoResponse( String id, String schoolId, String name, String grade, String academicYear, String status, String homeroomTeacherId, long studentCount, long assignmentCount, OffsetDateTime updatedAt )
- StudentRosterItemResponse · struct · L52-L64 — public record StudentRosterItemResponse( String id, String schoolId, String academicClassId, String studentCode, String fullName, String username, String authUserId, String email, String status, OffsetDateTime updatedAt )
- AssignmentSummaryItemResponse · struct · L66-L79 — public record AssignmentSummaryItemResponse( String id, String academicClassId, String quizId, String subjectId, OffsetDateTime dueAt, String status, String assignedBy, String recipientMode, List<AssignmentResourceResponse> resources, OffsetDateTime createdAt, OffsetDateTime updatedAt )
