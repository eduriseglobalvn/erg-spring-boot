# src/main/java/com/erg/ergspringboot/audit/AuditRecorded.java

- AuditRecorded · struct · L6-L27 — public record AuditRecorded( String eventId, int eventVersion, String tenantId, String actorId, String action, String resourceType, String resourceId, String eventHash, String correlationId, String causationId, OffsetDateTime occurredAt )
