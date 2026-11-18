# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningOutcomeCommandReceiptRepository.java

- LearningOutcomeCommandReceiptRepository · interface · L7-L10 — public interface LearningOutcomeCommandReceiptRepository extends JpaRepository<LearningOutcomeCommandReceipt, String>
- findByTenantIdAndIdempotencyKeyAndOperation · method · L8-L9 — Optional<LearningOutcomeCommandReceipt> findByTenantIdAndIdempotencyKeyAndOperation( String tenantId, String idempotencyKey, String operation);
