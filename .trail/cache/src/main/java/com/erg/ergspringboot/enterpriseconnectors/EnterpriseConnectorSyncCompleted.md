# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorSyncCompleted.java

- EnterpriseConnectorSyncCompleted · struct · L6-L16 — public record EnterpriseConnectorSyncCompleted(String eventId, String tenantId, String connectorId, String runId, String actorId, long aggregateVersion, String mode, int processed, int created, int updated, int failed, OffsetDateTime occurredAt, int schemaVersion, String correlationId, String causationId) implements EnterpriseConnectorEvent
- metadata · method · L11-L15 — @Override public ModuleEventMetadata metadata()
