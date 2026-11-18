# src/test/java/com/erg/ergspringboot/reporting/internal/ReportAggregateReconciliationWorkerTest.java

- ReportAggregateReconciliationWorkerTest · class · L15-L48 — class ReportAggregateReconciliationWorkerTest
- clear · method · L16-L16 — @AfterEach void clear()
- boundedWorkerReconcilesEachTaskUnderItsTenantAndClearsContext · method · L18-L40 — @Test void boundedWorkerReconcilesEachTaskUnderItsTenantAndClearsContext()
- {anonymous} · class · L21-L32 — new ReportAggregateReconciliationStore()
- claim · method · L22-L28 — public List<Task> claim(int limit)
- reconcile · method · L29-L31 — public void reconcile(Task task)
- ImmediateTransactionManager · class · L42-L47 — private static final class ImmediateTransactionManager extends AbstractPlatformTransactionManager
- doGetTransaction · method · L43-L43 — @Override protected Object doGetTransaction()
- doBegin · method · L44-L44 — @Override protected void doBegin(Object transaction, TransactionDefinition definition)
- doCommit · method · L45-L45 — @Override protected void doCommit(DefaultTransactionStatus status)
- doRollback · method · L46-L46 — @Override protected void doRollback(DefaultTransactionStatus status)
