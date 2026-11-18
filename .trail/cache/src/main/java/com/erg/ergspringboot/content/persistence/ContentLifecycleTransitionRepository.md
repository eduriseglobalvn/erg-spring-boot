# src/main/java/com/erg/ergspringboot/content/persistence/ContentLifecycleTransitionRepository.java

- ContentLifecycleTransitionRepository · interface · L7-L13 — public interface ContentLifecycleTransitionRepository extends JpaRepository<ContentLifecycleTransition, String>
- findByTenantIdAndResourceKindAndResourceIdAndIdempotencyKey · method · L8-L9 — Optional<ContentLifecycleTransition> findByTenantIdAndResourceKindAndResourceIdAndIdempotencyKey( String tenantId, String resourceKind, String resourceId, String idempotencyKey);
- findTopByTenantIdAndResourceKindAndResourceIdAndToStateOrderByCreatedAtDesc · method · L11-L12 — Optional<ContentLifecycleTransition> findTopByTenantIdAndResourceKindAndResourceIdAndToStateOrderByCreatedAtDesc( String tenantId, String resourceKind, String resourceId, String toState);
