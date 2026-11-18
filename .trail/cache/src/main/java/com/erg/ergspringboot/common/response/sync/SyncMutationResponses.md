# src/main/java/com/erg/ergspringboot/common/response/sync/SyncMutationResponses.java

- SyncMutationResponses · class · L6-L31 — public final class SyncMutationResponses
- SyncMutationResponses · method · L7-L7 — private SyncMutationResponses()
- MutationAck · struct · L9-L18 — public record MutationAck( String operationId, String idempotencyKey, String entityType, String entityId, String status, long serverVersion, OffsetDateTime serverTime, boolean replayed )
- ConflictPayload · struct · L20-L30 — public record ConflictPayload( String code, String operationId, String idempotencyKey, String entityType, String entityId, Long expectedVersion, Long actualVersion, OffsetDateTime serverTime, boolean retryable )
