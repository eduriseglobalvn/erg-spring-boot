# src/main/java/com/erg/ergspringboot/learningstandards/internal/LearningStandardsCommandJournal.java

- LearningStandardsCommandJournal · class · L15-L55 — final class LearningStandardsCommandJournal
- LearningStandardsCommandJournal · method · L20-L23 — LearningStandardsCommandJournal(LearningStandardsCommandReceiptRepository receipts, AuditOperations audit)
- begin · method · L25-L31 — LearningStandardsCommandReceipt begin(String tenant, String operation, String key, String hash)
- saveReceipt · method · L33-L43 — void saveReceipt(String tenant, String operation, String key, String hash, String aggregateType, String aggregateId)
- audit · method · L45-L54 — void audit(UserAccessContext access, String action, String resourceType, String resourceId, String key, Map<String, Object> details)
