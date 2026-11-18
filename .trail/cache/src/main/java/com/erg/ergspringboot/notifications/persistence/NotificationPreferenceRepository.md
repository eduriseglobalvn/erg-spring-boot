# src/main/java/com/erg/ergspringboot/notifications/persistence/NotificationPreferenceRepository.java

- NotificationPreferenceRepository · interface · L8-L36 — public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreferenceEntity, String>
- findByTenantIdAndUserIdAndPortalOrderByEventTypeAsc · method · L10-L14 — List<NotificationPreferenceEntity> findByTenantIdAndUserIdAndPortalOrderByEventTypeAsc( String tenantId, String userId, String portal );
- findByTenantIdAndUserIdAndPortalAndEventType · method · L16-L21 — Optional<NotificationPreferenceEntity> findByTenantIdAndUserIdAndPortalAndEventType( String tenantId, String userId, String portal, String eventType );
- findByTenantIdAndPortalAndEventTypeAndUserIdIn · method · L23-L28 — List<NotificationPreferenceEntity> findByTenantIdAndPortalAndEventTypeAndUserIdIn( String tenantId, String portal, String eventType, java.util.Collection<String> userIds );
- findByTenantIdAndUserIdAndPortalAndEventTypeIn · method · L30-L35 — List<NotificationPreferenceEntity> findByTenantIdAndUserIdAndPortalAndEventTypeIn( String tenantId, String userId, String portal, java.util.Collection<String> eventTypes );
