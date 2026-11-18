# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/OutcomeReceiptStore.java

- OutcomeReceiptStore · class · L14-L52 — @Component public class OutcomeReceiptStore
- OutcomeReceiptStore · method · L21-L23 — public OutcomeReceiptStore(LearningOutcomeCommandReceiptRepository receipts)
- begin · method · L26-L34 — LearningOutcomeCommandReceipt begin(String tenant, String operation, String key, String hash)
- save · method · L36-L45 — void save(String tenant, String operation, String key, String hash, String aggregateType, String aggregateId)
- lock · method · L47-L51 — private void lock(String lockKey)
