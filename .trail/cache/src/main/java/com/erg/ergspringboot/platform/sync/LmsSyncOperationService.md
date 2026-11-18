# src/main/java/com/erg/ergspringboot/platform/sync/LmsSyncOperationService.java

- LmsSyncOperationService · class · L32-L216 — @Service public class LmsSyncOperationService
- LmsSyncOperationService · method · L41-L44 — public LmsSyncOperationService(JdbcTemplate jdbc, ObjectMapper mapper)
- reserve · method · L47-L96 — @Transactional(value = "postgresTransactionManager") public Optional<Receipt> reserve( String tenantId, String accountId, String operationId, String idempotencyKey, String entityType, String entityId, Object payload, Long expectedVersion )
- complete · method · L98-L109 — @Transactional(value = "postgresTransactionManager") public MutationAck complete(Receipt receipt, Object result, long serverVersion)
- abandon · method · L111-L116 — @Transactional(value = "postgresTransactionManager") public void abandon(Receipt receipt)
- result · method · L118-L125 — public <T> T result(Receipt receipt, Class<T> type)
- payloadHash · method · L127-L134 — public String payloadHash(Object payload)
- serverTime · method · L136-L136 — public OffsetDateTime serverTime()
- find · method · L138-L150 — private Optional<Receipt> find(String tenant, String account, String key)
- findByOperation · method · L152-L164 — private Optional<Receipt> findByOperation(String tenant, String account, String operation)
- conflict · method · L166-L170 — private SyncConflictException conflict(String code, Receipt receipt, Long expected, Long actual, boolean retryable)
- json · method · L172-L175 — private String json(Object value)
- canonical · method · L177-L192 — private Object canonical(Object value)
- required · method · L194-L198 — private String required(String value, String field, int max)
- normalize · method · L200-L205 — private String normalize(String value, String field, int max)
- Receipt · struct · L207-L215 — public record Receipt(String tenantId, String accountId, String operationId, String idempotencyKey, String entityType, String entityId, String payloadHash, String status, Long serverVersion, String resultJson, OffsetDateTime createdAt, OffsetDateTime updatedAt, boolean replayed)
- asReplayed · method · L211-L214 — public Receipt asReplayed()
