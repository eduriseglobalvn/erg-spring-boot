# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationMessageRepository.java

- NotificationMessageRepository · interface · L7-L10 — public interface NotificationMessageRepository extends JpaRepository<NotificationMessageEntity, String>
- findByTenantIdAndDedupeKey · method · L9-L9 — Optional<NotificationMessageEntity> findByTenantIdAndDedupeKey(String tenantId, String dedupeKey);
