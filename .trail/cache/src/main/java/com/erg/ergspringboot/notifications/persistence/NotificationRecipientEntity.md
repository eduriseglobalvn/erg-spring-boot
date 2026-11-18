# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationRecipientEntity.java

- NotificationRecipientEntity · class · L18-L63 — @Entity @Table( name = "notification_recipients", indexes = { @Index(name = "idx_notification_recipients_inbox", columnList = "tenant_id, user_id, portal, status, created_at"), @Index(name = "idx_notification_recipients_unread", columnList = "tenant_id, user_id, portal") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class NotificationRecipientEntity extends BaseEntity
