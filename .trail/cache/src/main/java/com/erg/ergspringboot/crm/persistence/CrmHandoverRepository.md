# src/main/java/com/erg/ergspringboot/crm/persistence/CrmHandoverRepository.java

- CrmHandoverRepository · interface · L9-L17 — public interface CrmHandoverRepository extends JpaRepository<CrmHandover, String>
- findByTenantIdAndSchoolIdInOrderByCreatedAtDesc · method · L11-L11 — List<CrmHandover> findByTenantIdAndSchoolIdInOrderByCreatedAtDesc(String tenantId, Collection<String> schoolIds);
- findByTenantIdAndRequestedByAndIdempotencyKey · method · L13-L14 — Optional<CrmHandover> findByTenantIdAndRequestedByAndIdempotencyKey( String tenantId, String requestedBy, String idempotencyKey);
- findByIdAndTenantId · method · L16-L16 — Optional<CrmHandover> findByIdAndTenantId(String id, String tenantId);
