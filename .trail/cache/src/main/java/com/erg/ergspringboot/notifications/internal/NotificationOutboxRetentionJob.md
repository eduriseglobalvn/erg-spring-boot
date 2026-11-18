# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationOutboxRetentionJob.java

- NotificationOutboxRetentionJob · class · L22-L84 — @Component public class NotificationOutboxRetentionJob
- NotificationOutboxRetentionJob · method · L33-L36 — public NotificationOutboxRetentionJob( NotificationOutboxRepository repository, boolean enabled, int retentionDays, int batchSize)
- NotificationOutboxRetentionJob · method · L38-L46 — @Autowired public NotificationOutboxRetentionJob( NotificationOutboxRepository repository, @Value("${erg.notifications.outbox.retention.enabled:true}") boolean enabled, @Value("${erg.notifications.outbox.retention.days:90}") int retentionDays, @Value("${erg.notifications.outbox.retention.batch-size:1000}") int batchSize, ObjectProvider<ClusterJobLock> jobLock)
- NotificationOutboxRetentionJob · method · L48-L56 — NotificationOutboxRetentionJob( NotificationOutboxRepository repository, boolean enabled, int retentionDays, int batchSize, ClusterJobLock jobLock)
- purgeExpiredTerminal · method · L58-L70 — @Scheduled(cron = "${erg.notifications.outbox.retention.cron:0 30 3 * * *}") public void purgeExpiredTerminal()
- purge · method · L72-L83 — private void purge()
