# src/main/java/com/erg/ergspringboot/auth/internal/refresh/RefreshTokenHistoryRetentionJob.java

- RefreshTokenHistoryRetentionJob · class · L12-L47 — @Component public class RefreshTokenHistoryRetentionJob
- RefreshTokenHistoryRetentionJob · method · L19-L21 — public RefreshTokenHistoryRetentionJob(RefreshTokenHistoryRepository repository)
- RefreshTokenHistoryRetentionJob · method · L23-L27 — @Autowired public RefreshTokenHistoryRetentionJob(RefreshTokenHistoryRepository repository, ObjectProvider<ClusterJobLock> jobLock)
- RefreshTokenHistoryRetentionJob · method · L29-L32 — RefreshTokenHistoryRetentionJob(RefreshTokenHistoryRepository repository, ClusterJobLock jobLock)
- deleteExpiredHistory · method · L34-L42 — @Scheduled(cron = "${erg.auth.refresh-token-history.retention-cron:0 20 3 * * *}") public void deleteExpiredHistory()
- purge · method · L44-L46 — private void purge()
