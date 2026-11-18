# src/main/java/com/erg/ergspringboot/school/persistence/SchoolOperationalProfileRepository.java

- SchoolOperationalProfileRepository · interface · L8-L14 — public interface SchoolOperationalProfileRepository extends JpaRepository<SchoolOperationalProfile, String>
- countByTenantId · method · L9-L9 — long countByTenantId(String tenantId);
- findBySchoolIdAndTenantId · method · L11-L11 — Optional<SchoolOperationalProfile> findBySchoolIdAndTenantId(String schoolId, String tenantId);
- findByTenantIdOrderBySchoolIdAsc · method · L13-L13 — List<SchoolOperationalProfile> findByTenantIdOrderBySchoolIdAsc(String tenantId);
