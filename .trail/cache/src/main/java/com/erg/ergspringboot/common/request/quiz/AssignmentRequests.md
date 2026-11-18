# src/main/java/com/erg/ergspringboot/common/request/quiz/AssignmentRequests.java

- AssignmentRequests · class · L11-L87 — public final class AssignmentRequests
- AssignmentRequests · method · L13-L14 — private AssignmentRequests()
- CreateAssignmentRequest · struct · L16-L46 — public record CreateAssignmentRequest( String title, List<String> quizIds, String recipientMode, String classId, String groupId, List<String> studentIds, OffsetDateTime startAt, OffsetDateTime dueAt, Integer attemptLimit, Integer maxDurationMinutes, String teacherNote, Boolean offlineAllowed )
- CreateAssignmentRequest · method · L30-L45 — public CreateAssignmentRequest( String title, List<String> quizIds, String recipientMode, String classId, String groupId, List<String> studentIds, OffsetDateTime startAt, OffsetDateTime dueAt, Integer attemptLimit, Integer maxDurationMinutes, String teacherNote )
- UpdateAssignmentRequest · struct · L48-L69 — public record UpdateAssignmentRequest( String title, OffsetDateTime startAt, OffsetDateTime dueAt, Integer attemptLimit, Integer maxDurationMinutes, String teacherNote, String status, Boolean offlineAllowed )
- UpdateAssignmentRequest · method · L58-L68 — public UpdateAssignmentRequest( String title, OffsetDateTime startAt, OffsetDateTime dueAt, Integer attemptLimit, Integer maxDurationMinutes, String teacherNote, String status )
- UpdateRecipientsRequest · struct · L71-L77 — public record UpdateRecipientsRequest( String recipientMode, String classId, String groupId, List<String> studentIds )
- StudentGroupRequest · struct · L79-L86 — public record StudentGroupRequest( String name, String classId, String note, String color, List<String> studentIds )
