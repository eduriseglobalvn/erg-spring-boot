# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorDeprovisioned.java

- EnterpriseConnectorDeprovisioned · struct · L6-L16 — public record EnterpriseConnectorDeprovisioned(String eventId, String tenantId, String connectorId, String runId, String actorId, long aggregateVersion, int requested, int deprovisioned, int skipped, OffsetDateTime occurredAt, int schemaVersion, String correlationId, String causationId) implements EnterpriseConnectorEvent
- metadata · method · L11-L15 — @Override public ModuleEventMetadata metadata()
