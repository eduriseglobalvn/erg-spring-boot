# src/main/java/com/erg/ergspringboot/audit/AuditEntry.java

- AuditEntry · struct · L7-L25 — public record AuditEntry( String id, String tenantId, String actorId, String scopeType, String scopeId, String action, String resourceType, String resourceId, AuditOutcome outcome, String requestId, String correlationId, String causationId, Map<String, Object> details, String eventHash, OffsetDateTime occurredAt, OffsetDateTime retentionUntil )
