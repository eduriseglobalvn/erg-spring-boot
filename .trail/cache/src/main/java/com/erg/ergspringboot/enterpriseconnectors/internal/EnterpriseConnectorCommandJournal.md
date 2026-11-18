# src/main/java/com/erg/ergspringboot/enterpriseconnectors/internal/EnterpriseConnectorCommandJournal.java

- EnterpriseConnectorCommandJournal · class · L28-L128 — final class EnterpriseConnectorCommandJournal
- Claim · struct · L31-L32 — record Claim(EnterpriseConnector connector, EnterpriseConnectorRun run, boolean replay)
- EnterpriseConnectorCommandJournal · method · L39-L46 — EnterpriseConnectorCommandJournal(EnterpriseConnectorCommandReceiptRepository receipts, EnterpriseConnectorRunRepository runs, AuditOperations audit, TransactionTemplate transaction)
- claim · method · L49-L66 — Claim claim(String tenant, String operation, String key, String hash, Supplier<Claim> create)
- begin · method · L68-L74 — EnterpriseConnectorCommandReceipt begin(String tenant, String operation, String key, String hash)
- saveReceipt · method · L76-L86 — void saveReceipt(String tenant, String operation, String key, String hash, String aggregateType, String aggregateId)
- audit · method · L88-L97 — void audit(UserAccessContext access, String action, String resourceType, String resourceId, String key, Map<String, Object> details)
- recordProviderFailure · method · L100-L107 — EnterpriseConnectorRun recordProviderFailure(String tenant, String runId)
- newRun · method · L109-L122 — EnterpriseConnectorRun newRun(EnterpriseConnector connector, String mode, String status, String userId)
- findRun · method · L124-L127 — private EnterpriseConnectorRun findRun(String tenant, String id)
