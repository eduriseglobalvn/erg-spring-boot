# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationTopicMembershipRepository.java

- NotificationTopicMembershipRepository · interface · L7-L10 — public interface NotificationTopicMembershipRepository extends JpaRepository<NotificationTopicMembershipEntity, String>
- findByDeviceRegistrationIdAndTopicName · method · L9-L9 — Optional<NotificationTopicMembershipEntity> findByDeviceRegistrationIdAndTopicName(String deviceRegistrationId, String topicName);
