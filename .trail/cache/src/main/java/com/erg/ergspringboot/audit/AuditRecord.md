# src/main/java/com/erg/ergspringboot/audit/AuditRecord.java

- AuditRecord · struct · L8-L37 — public record AuditRecord( String tenantId, String actorId, String scopeType, String scopeId, String action, String resourceType, String resourceId, AuditOutcome outcome, String requestId, String correlationId, String causationId, Map<String, Object> details, String idempotencyKey, OffsetDateTime occurredAt, OffsetDateTime retentionUntil )
- required · method · L33-L36 — private static String required(String value, String field)
