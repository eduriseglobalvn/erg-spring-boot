# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationOutboxEntity.java

- NotificationOutboxEntity · class · L17-L74 — @Entity @Table( name = "notification_outbox", indexes = { @Index(name = "idx_notification_outbox_pickup", columnList = "status, next_attempt_at, created_at"), @Index(name = "idx_notification_outbox_notification", columnList = "notification_id") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class NotificationOutboxEntity extends BaseEntity
