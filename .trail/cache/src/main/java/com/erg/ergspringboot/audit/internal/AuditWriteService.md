# src/main/java/com/erg/ergspringboot/audit/internal/AuditWriteService.java

- AuditWriteService · class · L23-L128 — @Service public class AuditWriteService
- AuditWriteService · method · L33-L52 — @Autowired public AuditWriteService( AuditEventRepository repository, AuditRedactionPolicy redaction, AuditHashChain hashChain, EntityManager entityManager, ApplicationEventPublisher events, @Value("${erg.audit.retention.default-days:365}") int defaultRetentionDays )
- append · method · L54-L103 — @Transactional("postgresTransactionManager") public AuditEvent append(AuditRecord request)
- sameIntent · method · L105-L110 — private boolean sameIntent(AuditEvent existing, AuditRecord request)
- lockTenant · method · L112-L116 — private void lockTenant(String tenantId)
- normalize · method · L118-L123 — private String normalize(String value, String fallback, String secondFallback)
- normalize · method · L125-L127 — private String normalize(String value)
