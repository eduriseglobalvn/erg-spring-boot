# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationCommand.java

- NotificationCommand · struct · L6-L22 — public record NotificationCommand( String tenantId, String createdBy, String idempotencyKey, String eventType, String sourceType, String sourceId, String title, String bodyPreview, String actionUrl, String priority, String portal, List<String> userIds, String topicName, Map<String, String> data )
