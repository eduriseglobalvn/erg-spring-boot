# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorResponses.java

- EnterpriseConnectorResponses · class · L7-L68 — public final class EnterpriseConnectorResponses
- EnterpriseConnectorResponses · method · L8-L9 — private EnterpriseConnectorResponses()
- ConnectorResponse · struct · L11-L26 — public record ConnectorResponse( String id, String tenantId, String providerKind, String adapterKey, String providerKey, String displayName, String endpoint, String secretRef, String mappingVersion, String mappingHash, String status, long recordVersion, OffsetDateTime createdAt, OffsetDateTime updatedAt)
- SyncPreviewResponse · struct · L28-L40 — public record SyncPreviewResponse( String connectorId, String runId, String mode, int additions, int updates, int removals, int total, List<String> sampleExternalIds, String status, long recordVersion, OffsetDateTime createdAt)
- SyncRunResponse · struct · L42-L56 — public record SyncRunResponse( String connectorId, String runId, String mode, int processed, int created, int updated, int failed, int retryCount, String status, String errorCode, long recordVersion, OffsetDateTime createdAt, OffsetDateTime updatedAt)
- DeprovisionResponse · struct · L58-L67 — public record DeprovisionResponse( String connectorId, String runId, int requested, int deprovisioned, int skipped, String status, long recordVersion, OffsetDateTime createdAt)
