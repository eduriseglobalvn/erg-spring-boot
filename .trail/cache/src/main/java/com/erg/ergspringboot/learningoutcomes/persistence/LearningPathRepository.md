# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningPathRepository.java

- LearningPathRepository · interface · L8-L12 — public interface LearningPathRepository extends JpaRepository<LearningPath, String>
- findByTenantIdAndId · method · L9-L9 — Optional<LearningPath> findByTenantIdAndId(String tenantId, String id);
- findTop100ByTenantIdOrderByUpdatedAtDesc · method · L10-L10 — List<LearningPath> findTop100ByTenantIdOrderByUpdatedAtDesc(String tenantId);
- findTop100ByTenantIdAndStatusOrderByUpdatedAtDesc · method · L11-L11 — List<LearningPath> findTop100ByTenantIdAndStatusOrderByUpdatedAtDesc(String tenantId, String status);
