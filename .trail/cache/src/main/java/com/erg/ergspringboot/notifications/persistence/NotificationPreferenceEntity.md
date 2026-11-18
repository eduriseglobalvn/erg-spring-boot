# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationPreferenceEntity.java

- NotificationPreferenceEntity · class · L16-L53 — @Entity @Table( name = "notification_preferences", indexes = { @Index(name = "uq_notification_preferences_user_event", columnList = "tenant_id, user_id, portal, event_type", unique = true) } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class NotificationPreferenceEntity extends BaseEntity
