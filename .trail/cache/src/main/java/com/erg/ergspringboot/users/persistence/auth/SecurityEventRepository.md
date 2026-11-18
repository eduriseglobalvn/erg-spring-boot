# src/main/java/com/erg/ergspringboot/users/persistence/auth/SecurityEventRepository.java

- SecurityEventRepository · interface · L11-L27 — public interface SecurityEventRepository extends JpaRepository<SecurityEvent, String>
- countByTenantIdAndUserIdAndEventTypeAndOccurredAtAfter · method · L12-L17 — long countByTenantIdAndUserIdAndEventTypeAndOccurredAtAfter( String tenantId, String userId, String eventType, OffsetDateTime occurredAt );
- findByUserIdAndTenantIdOrderByOccurredAtDesc · method · L19-L19 — List<SecurityEvent> findByUserIdAndTenantIdOrderByOccurredAtDesc(String userId, String tenantId);
- findByTenantIdAndUserIdInOrderByOccurredAtDesc · method · L21-L21 — List<SecurityEvent> findByTenantIdAndUserIdInOrderByOccurredAtDesc(String tenantId, Collection<String> userIds);
- findByTenantIdOrderByOccurredAtDescIdDesc · method · L23-L23 — Page<SecurityEvent> findByTenantIdOrderByOccurredAtDescIdDesc(String tenantId, Pageable pageable);
- findByTenantIdAndUserIdOrderByOccurredAtDescIdDesc · method · L25-L26 — Page<SecurityEvent> findByTenantIdAndUserIdOrderByOccurredAtDescIdDesc( String tenantId, String userId, Pageable pageable);
