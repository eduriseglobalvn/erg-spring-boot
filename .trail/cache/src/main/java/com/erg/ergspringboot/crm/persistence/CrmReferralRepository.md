# src/main/java/com/erg/ergspringboot/crm/persistence/CrmReferralRepository.java

- CrmReferralRepository · interface · L7-L10 — public interface CrmReferralRepository extends JpaRepository<CrmReferral, String>
- findByTenantIdAndSchoolIdOrderByCreatedAtAsc · method · L9-L9 — List<CrmReferral> findByTenantIdAndSchoolIdOrderByCreatedAtAsc(String tenantId, String schoolId);
