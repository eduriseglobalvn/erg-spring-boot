# src/main/java/com/erg/ergspringboot/crm/persistence/CrmSchoolProfileRepository.java

- CrmSchoolProfileRepository · interface · L9-L16 — public interface CrmSchoolProfileRepository extends JpaRepository<CrmSchoolProfile, String>
- findByIdAndTenantId · method · L11-L11 — Optional<CrmSchoolProfile> findByIdAndTenantId(String id, String tenantId);
- findFirstByTenantIdAndSchoolId · method · L13-L13 — Optional<CrmSchoolProfile> findFirstByTenantIdAndSchoolId(String tenantId, String schoolId);
- findByTenantIdAndSchoolIdIn · method · L15-L15 — List<CrmSchoolProfile> findByTenantIdAndSchoolIdIn(String tenantId, Collection<String> schoolIds);
