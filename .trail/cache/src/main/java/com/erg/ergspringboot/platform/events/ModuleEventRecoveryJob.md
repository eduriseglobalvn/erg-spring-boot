# src/main/java/com/erg/ergspringboot/platform/events/ModuleEventRecoveryJob.java

- ModuleEventRecoveryJob · class · L31-L170 — @Component @ConditionalOnProperty(name = "erg.module-events.recovery.enabled", havingValue = "true", matchIfMissing = true) public class ModuleEventRecoveryJob
- ModuleEventRecoveryJob · method · L73-L82 — @Autowired public ModuleEventRecoveryJob(FailedEventPublications failed, IncompleteEventPublications incomplete, ErgModuleEventsProperties properties, ObjectProvider<JdbcTemplate> jdbc, ObjectProvider<ClusterJobLock> jobLock, ObjectProvider<MeterRegistry> meterRegistry)
- ModuleEventRecoveryJob · method · L85-L88 — public ModuleEventRecoveryJob(FailedEventPublications failed, IncompleteEventPublications incomplete, int batchSize, int maxInFlight, Duration minAge)
- ModuleEventRecoveryJob · method · L90-L107 — public ModuleEventRecoveryJob(FailedEventPublications failed, IncompleteEventPublications incomplete, int batchSize, int maxInFlight, Duration minAge, int maxAttempts, int quarantineBatchSize, JdbcTemplate jdbc, ClusterJobLock jobLock, MeterRegistry meterRegistry)
- recover · method · L109-L123 — @Scheduled(fixedDelayString = "${erg.module-events.recovery.fixed-delay:30000}") public void recover()
- recoverOnce · method · L125-L134 — private void recoverOnce()
- quarantineExhausted · method · L136-L153 — int quarantineExhausted()
- resubmitFailed · method · L155-L161 — private void resubmitFailed(ResubmissionOptions options)
- resubmitIncomplete · method · L163-L169 — private void resubmitIncomplete(ResubmissionOptions options)
