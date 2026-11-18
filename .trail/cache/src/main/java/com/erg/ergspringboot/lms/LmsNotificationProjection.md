# src/main/java/com/erg/ergspringboot/lms/LmsNotificationProjection.java

- LmsNotificationProjection · interface · L7-L25 — public interface LmsNotificationProjection
- assignmentAudience · method · L9-L9 — Optional<AssignmentAudience> assignmentAudience(String tenantId, String assignmentId);
- studentName · method · L11-L11 — Optional<String> studentName(String tenantId, String studentId);
- AssignmentAudience · struct · L14-L24 — record AssignmentAudience( String assignmentId, String title, String classId, String assignedBy, List<String> studentUserIds )
