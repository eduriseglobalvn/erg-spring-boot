# src/main/java/com/erg/ergspringboot/audit/AuditOperations.java

- AuditOperations · class · L13-L71 — @Service public class AuditOperations
- AuditOperations · method · L19-L23 — public AuditOperations(AuditWriteService writes, AuditQueryService reads, AuditLegalHoldService legalHolds)
- setLegalHold · method · L26-L28 — public void setLegalHold(UserAccessContext access, String eventId, boolean legalHold, String requestId)
- record · method · L30-L32 — public AuditEntry record(AuditRecord record)
- query · method · L34-L36 — public AuditPage query(UserAccessContext access, AuditQuery query)
- export · method · L42-L62 — public AuditPage export(UserAccessContext access, AuditQuery query, String requestId)
- toEntry · method · L64-L70 — private AuditEntry toEntry(com.erg.ergspringboot.audit.persistence.AuditEvent event)
