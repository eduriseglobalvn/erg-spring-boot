# src/main/java/com/erg/ergspringboot/common/response/quiz/AssignmentResponses.java

- AssignmentResponses · class · L10-L38 — public final class AssignmentResponses
- AssignmentResponses · method · L12-L13 — private AssignmentResponses()
- CreateAssignmentResponse · struct · L15-L20 — public record CreateAssignmentResponse( String assignmentId, int recipientCount, List<AssignmentResourceResponse> resources )
- AssignmentResourceResponse · struct · L22-L27 — public record AssignmentResourceResponse( String quizId, String quizVersionId, String quizVersionLabel )
- StudentGroupResponse · struct · L29-L37 — public record StudentGroupResponse( String groupId, String name, String classId, String note, String color, int studentCount )
