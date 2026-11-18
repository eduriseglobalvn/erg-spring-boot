# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorRegistered.java

- EnterpriseConnectorRegistered · struct · L6-L15 — public record EnterpriseConnectorRegistered(String eventId, String tenantId, String connectorId, String actorId, long aggregateVersion, OffsetDateTime occurredAt, int schemaVersion, String correlationId, String causationId) implements EnterpriseConnectorEvent
- metadata · method · L10-L14 — @Override public ModuleEventMetadata metadata()
