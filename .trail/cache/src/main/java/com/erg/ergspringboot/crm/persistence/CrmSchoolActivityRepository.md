# src/main/java/com/erg/ergspringboot/crm/persistence/CrmSchoolActivityRepository.java

- CrmSchoolActivityRepository · interface · L9-L21 — public interface CrmSchoolActivityRepository extends JpaRepository<CrmSchoolActivity, String>
- findByIdAndTenantId · method · L11-L11 — Optional<CrmSchoolActivity> findByIdAndTenantId(String id, String tenantId);
- findByTenantIdAndSchoolIdOrderByCreatedAtDesc · method · L13-L13 — List<CrmSchoolActivity> findByTenantIdAndSchoolIdOrderByCreatedAtDesc(String tenantId, String schoolId);
- findByTenantIdAndSchoolIdInOrderByDueAtAsc · method · L15-L15 — List<CrmSchoolActivity> findByTenantIdAndSchoolIdInOrderByDueAtAsc(String tenantId, Collection<String> schoolIds);
- findByTenantIdAndSchoolIdAndIdIn · method · L17-L17 — List<CrmSchoolActivity> findByTenantIdAndSchoolIdAndIdIn(String tenantId, String schoolId, Collection<String> ids);
- findByTenantIdAndActorUserIdAndIdempotencyKey · method · L19-L20 — Optional<CrmSchoolActivity> findByTenantIdAndActorUserIdAndIdempotencyKey( String tenantId, String actorUserId, String idempotencyKey);
