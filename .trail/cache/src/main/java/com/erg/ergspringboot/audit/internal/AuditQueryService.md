# src/main/java/com/erg/ergspringboot/audit/internal/AuditQueryService.java

- AuditQueryService · class · L16-L56 — @Service public class AuditQueryService
- AuditQueryService · method · L21-L24 — public AuditQueryService(AuditEventRepository repository, AuditRedactionPolicy redaction)
- query · method · L26-L41 — @Transactional(value = "postgresTransactionManager", readOnly = true) public AuditPage query(UserAccessContext access, AuditQuery query)
- entry · method · L43-L50 — private AuditEntry entry(AuditEvent event)
- safeIds · method · L52-L55 — private List<String> safeIds(List<String> ids)
