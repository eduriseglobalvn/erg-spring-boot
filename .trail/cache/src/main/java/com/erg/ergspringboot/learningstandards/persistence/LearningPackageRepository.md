# src/main/java/com/erg/ergspringboot/learningstandards/persistence/LearningPackageRepository.java

- LearningPackageRepository · interface · L8-L16 — public interface LearningPackageRepository extends JpaRepository<LearningPackage, String>
- findByTenantIdAndId · method · L9-L9 — Optional<LearningPackage> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndArtifactKey · method · L11-L11 — Optional<LearningPackage> findByTenantIdAndArtifactKey(String tenantId, String artifactKey);
- findTop100ByTenantIdOrderByUpdatedAtDesc · method · L13-L13 — List<LearningPackage> findTop100ByTenantIdOrderByUpdatedAtDesc(String tenantId);
- findTop100ByTenantIdAndStatusOrderByUpdatedAtDesc · method · L15-L15 — List<LearningPackage> findTop100ByTenantIdAndStatusOrderByUpdatedAtDesc(String tenantId, String status);
