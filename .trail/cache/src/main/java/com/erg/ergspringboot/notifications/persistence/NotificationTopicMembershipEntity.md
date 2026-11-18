# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationTopicMembershipEntity.java

- NotificationTopicMembershipEntity · class · L14-L47 — @Entity @Table( name = "notification_topic_memberships", indexes = { @Index(name = "idx_notification_topic_name", columnList = "tenant_id, topic_name, membership_status") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class NotificationTopicMembershipEntity extends BaseEntity
