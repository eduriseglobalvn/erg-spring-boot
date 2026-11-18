# src/main/java/com/erg/ergspringboot/notifications/NotificationAdminOperations.java

- NotificationAdminOperations · class · L16-L68 — @Service public class NotificationAdminOperations
- NotificationAdminOperations · method · L22-L30 — public NotificationAdminOperations( NotificationCommandService commands, NotificationOutboxWorker worker, NotificationOutboxRepository outbox )
- send · method · L32-L50 — public AdminSendResponse send(String tenantId, String actorUserId, AdminSendRequest body)
- stats · method · L52-L59 — public AdminStatsResponse stats(String tenantId)
- runOutbox · method · L61-L63 — public OutboxRunResponse runOutbox(String tenantId)
- replayDeadLetters · method · L65-L67 — public DeadLetterReplayResponse replayDeadLetters(String tenantId, int limit)
