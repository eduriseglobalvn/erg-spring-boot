# src/main/java/com/erg/ergspringboot/common/response/notifications/NotificationResponses.java

- NotificationResponses · class · L8-L87 — public final class NotificationResponses
- NotificationResponses · method · L10-L11 — private NotificationResponses()
- NotificationItemResponse · struct · L13-L29 — public record NotificationItemResponse( String id, String recipientId, String eventType, String sourceType, String sourceId, String title, String bodyPreview, String actionUrl, String priority, String channel, String status, OffsetDateTime readAt, OffsetDateTime createdAt, Map<String, String> data )
- NotificationPageResponse · struct · L31-L32 — public record NotificationPageResponse(PageResponse<NotificationItemResponse> notifications)
- UnreadCountResponse · struct · L34-L35 — public record UnreadCountResponse(long unread)
- MarkReadResponse · struct · L37-L38 — public record MarkReadResponse(boolean read, int updated)
- ArchiveResponse · struct · L40-L41 — public record ArchiveResponse(boolean archived)
- DeviceRegistrationResponse · struct · L43-L51 — public record DeviceRegistrationResponse( String id, String portal, String platform, String permissionState, boolean enabled, OffsetDateTime lastSeenAt )
- NotificationPreferenceResponse · struct · L53-L60 — public record NotificationPreferenceResponse( String eventType, boolean pushEnabled, boolean inboxEnabled, boolean emailEnabled, Map<String, String> quietHours )
- AdminSendResponse · struct · L62-L67 — public record AdminSendResponse( String notificationId, int recipientCount, int outboxCount )
- AdminStatsResponse · struct · L69-L75 — public record AdminStatsResponse( long pending, long retry, long sent, long dead )
- OutboxRunResponse · struct · L77-L78 — public record OutboxRunResponse(int processed, int sent, int failed, int retried, int dead)
- DeadLetterReplayResponse · struct · L80-L81 — public record DeadLetterReplayResponse(int requeued)
- page · method · L83-L86 — public static PageResponse<NotificationItemResponse> page(List<NotificationItemResponse> items, int page, int size, long total)
