# src/main/java/com/erg/ergspringboot/platform/webhook/WebhookRetentionJob.java

- WebhookRetentionJob · class · L16-L77 — @Component public class WebhookRetentionJob
- WebhookRetentionJob · method · L25-L28 — @Autowired public WebhookRetentionJob(JdbcTemplate jdbc, WebhookProperties properties, ObjectProvider<ClusterJobLock> jobLock)
- WebhookRetentionJob · method · L30-L34 — WebhookRetentionJob(JdbcTemplate jdbc, WebhookProperties properties, ClusterJobLock jobLock)
- scheduledPurge · method · L36-L43 — @Scheduled(cron = "${erg.webhook.retention-cron:0 40 3 * * *}") public void scheduledPurge()
- purge · method · L45-L63 — int purge()
- loop · method · L65-L76 — private int loop(String sql, int batch, Object... leadingArgs)
