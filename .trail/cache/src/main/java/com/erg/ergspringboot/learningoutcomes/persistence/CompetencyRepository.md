# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/CompetencyRepository.java

- CompetencyRepository · interface · L8-L14 — public interface CompetencyRepository extends JpaRepository<Competency, String>
- findByTenantIdAndId · method · L9-L9 — Optional<Competency> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndCode · method · L10-L10 — Optional<Competency> findByTenantIdAndCode(String tenantId, String code);
- findTop100ByTenantIdOrderByUpdatedAtDesc · method · L11-L11 — List<Competency> findTop100ByTenantIdOrderByUpdatedAtDesc(String tenantId);
- findTop100ByTenantIdAndEducationUnitIdOrderByUpdatedAtDesc · method · L12-L13 — List<Competency> findTop100ByTenantIdAndEducationUnitIdOrderByUpdatedAtDesc( String tenantId, String educationUnitId);
