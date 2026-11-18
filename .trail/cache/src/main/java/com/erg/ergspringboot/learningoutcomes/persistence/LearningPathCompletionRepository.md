# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningPathCompletionRepository.java

- LearningPathCompletionRepository · interface · L8-L16 — public interface LearningPathCompletionRepository extends JpaRepository<LearningPathCompletion, String>
- findByTenantIdAndId · method · L9-L9 — Optional<LearningPathCompletion> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndLearnerIdAndLearningPathId · method · L11-L12 — Optional<LearningPathCompletion> findByTenantIdAndLearnerIdAndLearningPathId( String tenantId, String learnerId, String learningPathId);
- findTop100ByTenantIdAndLearnerIdOrderByEvaluatedAtDesc · method · L14-L15 — List<LearningPathCompletion> findTop100ByTenantIdAndLearnerIdOrderByEvaluatedAtDesc( String tenantId, String learnerId);
