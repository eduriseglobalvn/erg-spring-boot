# src/main/java/com/erg/ergspringboot/learningstandards/persistence/LearningStandardsCommandReceiptRepository.java

- LearningStandardsCommandReceiptRepository · interface · L7-L11 — public interface LearningStandardsCommandReceiptRepository extends JpaRepository<LearningStandardsCommandReceipt, String>
- findByTenantIdAndIdempotencyKeyAndOperation · method · L9-L10 — Optional<LearningStandardsCommandReceipt> findByTenantIdAndIdempotencyKeyAndOperation( String tenantId, String idempotencyKey, String operation);
