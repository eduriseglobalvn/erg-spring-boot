# src/main/java/com/erg/ergspringboot/reporting/internal/ReportAggregateReconciliationWorker.java

- ReportAggregateReconciliationWorker · class · L11-L45 — @Service @ConditionalOnProperty(prefix = "erg.reporting.reconciliation", name = "enabled", havingValue = "true", matchIfMissing = true) public class ReportAggregateReconciliationWorker
- ReportAggregateReconciliationWorker · method · L18-L22 — public ReportAggregateReconciliationWorker( ReportAggregateReconciliationStore store, PlatformTransactionManager transactionManager)
- scheduledRun · method · L24-L27 — @Scheduled(fixedDelayString = "${erg.reporting.reconciliation.fixed-delay-ms:5000}") public void scheduledRun()
- runDueBatch · method · L29-L44 — public int runDueBatch()
