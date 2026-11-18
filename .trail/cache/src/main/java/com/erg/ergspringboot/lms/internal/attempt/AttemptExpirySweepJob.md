# src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptExpirySweepJob.java

- AttemptExpirySweepJob · class · L22-L80 — @Component public class AttemptExpirySweepJob
- AttemptExpirySweepJob · method · L33-L41 — @Autowired public AttemptExpirySweepJob( AttemptExpiryRepository candidates, LmsAttemptUseCase attempts, @Value("${erg.lms.attempt-expiry-sweep.enabled:true}") boolean enabled, @Value("${erg.lms.attempt-expiry-sweep.batch-size:200}") int batchSize, ObjectProvider<ClusterJobLock> jobLock)
- AttemptExpirySweepJob · method · L43-L50 — AttemptExpirySweepJob(AttemptExpiryRepository candidates, LmsAttemptUseCase attempts, boolean enabled, int batchSize, ClusterJobLock jobLock)
- sweep · method · L52-L60 — @Scheduled(fixedDelayString = "${erg.lms.attempt-expiry-sweep.fixed-delay-ms:300000}") public void sweep()
- closeExpired · method · L62-L79 — int closeExpired()
