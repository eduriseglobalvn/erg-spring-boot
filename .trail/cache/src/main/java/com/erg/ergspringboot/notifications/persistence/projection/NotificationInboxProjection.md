# src/main/java/com/erg/ergspringboot/notifications/persistence/projection/NotificationInboxProjection.java

- NotificationInboxProjection · struct · L6-L26 — public record NotificationInboxProjection( String recipientId, String notificationId, String tenantId, String userId, String portal, String recipientStatus, OffsetDateTime readAt, OffsetDateTime archivedAt, String eventType, String sourceType, String sourceId, String title, String bodyPreview, String actionUrl, String priority, String channel, Map<String, String> payloadData, OffsetDateTime createdAt )
