# src/test/java/com/erg/ergspringboot/auth/internal/outbox/TransactionalOutboxWorkerTest.java

- TransactionalOutboxWorkerTest · class · L29-L141 — @ExtendWith(MockitoExtension.class) class TransactionalOutboxWorkerTest
- clearTenantContext · method · L34-L37 — @AfterEach void clearTenantContext()
- claimsCrossTenantBatchInMaintenanceScopeAndRestoresCallerContext · method · L39-L54 — @Test void claimsCrossTenantBatchInMaintenanceScopeAndRestoresCallerContext()
- transientProviderFailureMovesEventToRetryWithLeaseCleared · method · L56-L73 — @Test void transientProviderFailureMovesEventToRetryWithLeaseCleared()
- decryptsRecipientWrittenByTheTransactionalMailSender · method · L75-L92 — @Test void decryptsRecipientWrittenByTheTransactionalMailSender()
- claimStampsPerInstanceOwnerAndSkipsRowsWhoseLeaseWasReclaimed · method · L94-L108 — @Test void claimStampsPerInstanceOwnerAndSkipsRowsWhoseLeaseWasReclaimed()
- resultIsNotRecordedAfterLosingTheLease · method · L110-L123 — @Test void resultIsNotRecordedAfterLosingTheLease()
- event · method · L125-L133 — private OutboxEvent event()
- ImmediateTransactionManager · class · L135-L140 — private static final class ImmediateTransactionManager extends AbstractPlatformTransactionManager
- doGetTransaction · method · L136-L136 — @Override protected Object doGetTransaction()
- doBegin · method · L137-L137 — @Override protected void doBegin(Object transaction, TransactionDefinition definition)
- doCommit · method · L138-L138 — @Override protected void doCommit(DefaultTransactionStatus status)
- doRollback · method · L139-L139 — @Override protected void doRollback(DefaultTransactionStatus status)
