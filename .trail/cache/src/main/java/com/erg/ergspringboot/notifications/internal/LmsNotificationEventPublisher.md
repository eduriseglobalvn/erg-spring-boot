# src/main/java/com/erg/ergspringboot/notifications/internal/LmsNotificationEventPublisher.java

- LmsNotificationEventPublisher · class · L33-L343 — @Service public class LmsNotificationEventPublisher
- LmsNotificationEventPublisher · method · L40-L42 — public LmsNotificationEventPublisher(NotificationCommandService notificationCommandService)
- assignmentCreated · method · L58-L93 — public void assignmentCreated( String idempotencyKey, String tenantId, String assignmentId, String assignmentTitle, String classId, List<String> studentUserIds, String createdBy )
- assignmentDueSoon · method · L109-L148 — public void assignmentDueSoon( String tenantId, String assignmentId, String assignmentTitle, String dueAt, List<String> studentUserIds )
- assignmentOverdue · method · L164-L203 — public void assignmentOverdue( String tenantId, String assignmentId, String assignmentTitle, String dueAt, List<String> studentUserIds )
- attemptSubmitted · method · L220-L261 — public void attemptSubmitted( String idempotencyKey, String tenantId, String assignmentId, String assignmentTitle, String attemptId, String studentId, String studentName, List<String> teacherUserIds )
- supportNeededLowScore · method · L281-L327 — public void supportNeededLowScore( String idempotencyKey, String tenantId, String assignmentId, String assignmentTitle, String attemptId, String studentId, String studentName, double score, double maxScore, List<String> recipientUserIds )
- safeLabel · method · L333-L335 — private static String safeLabel(String value)
- formatScore · method · L337-L342 — private static String formatScore(double score)
