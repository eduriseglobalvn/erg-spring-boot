# src/main/java/com/erg/ergspringboot/audit/internal/AuditRetentionService.java

- AuditRetentionService · class · L25-L91 — @Service @ConditionalOnProperty(name = "erg.audit.retention.enabled", havingValue = "true", matchIfMissing = true) public class AuditRetentionService
- AuditRetentionService · method · L36-L39 — public AuditRetentionService( AuditEventRepository repository, EntityManager entityManager, int batchSize, int retentionDays)
- AuditRetentionService · method · L41-L50 — @Autowired public AuditRetentionService( AuditEventRepository repository, EntityManager entityManager, @Value("${erg.audit.retention.batch-size:500}") int batchSize, @Value("${erg.audit.retention.default-days:365}") int retentionDays, ObjectProvider<ClusterJobLock> jobLock )
- AuditRetentionService · method · L52-L62 — AuditRetentionService( AuditEventRepository repository, EntityManager entityManager, int batchSize, int retentionDays, ClusterJobLock jobLock)
- runScheduled · method · L64-L72 — @Scheduled(fixedDelayString = "${erg.audit.retention.fixed-delay:3600000}") @Transactional("postgresTransactionManager") public void runScheduled()
- purge · method · L74-L90 — @Transactional("postgresTransactionManager") public int purge(OffsetDateTime cutoff)
