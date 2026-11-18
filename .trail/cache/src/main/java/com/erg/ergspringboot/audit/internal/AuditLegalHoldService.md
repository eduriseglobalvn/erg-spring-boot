# src/main/java/com/erg/ergspringboot/audit/internal/AuditLegalHoldService.java

- AuditLegalHoldService · class · L24-L65 — @Service public class AuditLegalHoldService
- AuditLegalHoldService · method · L32-L36 — public AuditLegalHoldService(AuditEventRepository repository, ErgPolicyService policy, AuditWriteService writes)
- setLegalHold · method · L38-L56 — @Transactional("postgresTransactionManager") public void setLegalHold(UserAccessContext access, String eventId, boolean legalHold, String requestId)
- currentPrincipalHas · method · L58-L64 — private boolean currentPrincipalHas(UserAccessContext access)
