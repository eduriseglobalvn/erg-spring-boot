# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/CompetencyAttainmentRepository.java

- CompetencyAttainmentRepository · interface · L8-L16 — public interface CompetencyAttainmentRepository extends JpaRepository<CompetencyAttainment, String>
- findByTenantIdAndId · method · L9-L9 — Optional<CompetencyAttainment> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndLearnerIdAndCompetencyIdAndLearningPathId · method · L10-L11 — Optional<CompetencyAttainment> findByTenantIdAndLearnerIdAndCompetencyIdAndLearningPathId( String tenantId, String learnerId, String competencyId, String learningPathId);
- findTop100ByTenantIdAndLearnerIdOrderByAchievedAtDesc · method · L12-L13 — List<CompetencyAttainment> findTop100ByTenantIdAndLearnerIdOrderByAchievedAtDesc( String tenantId, String learnerId);
- findAllByTenantIdAndLearnerIdOrderByAchievedAtDesc · method · L14-L15 — List<CompetencyAttainment> findAllByTenantIdAndLearnerIdOrderByAchievedAtDesc( String tenantId, String learnerId);
