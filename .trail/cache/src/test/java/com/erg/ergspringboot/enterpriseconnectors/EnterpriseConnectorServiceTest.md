# src/test/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorServiceTest.java

- EnterpriseConnectorServiceTest · class · L42-L278 — class EnterpriseConnectorServiceTest
- setUp · method · L55-L81 — @BeforeEach void setUp()
- tearDown · method · L83-L87 — @AfterEach void tearDown() throws Exception
- registerIsTenantScopedRedactsSecretAndReplaysIdempotently · method · L89-L110 — @Test void registerIsTenantScopedRedactsSecretAndReplaysIdempotently()
- dryRunSyncAndExplicitDeprovisionProduceBoundedResults · method · L112-L136 — @Test void dryRunSyncAndExplicitDeprovisionProduceBoundedResults()
- missingTenantFailsClosedBeforeRepositoryAccess · method · L138-L145 — @Test void missingTenantFailsClosedBeforeRepositoryAccess()
- conflictingIdempotencyKeyCannotReplayAnotherPayload · method · L147-L162 — @Test void conflictingIdempotencyKeyCannotReplayAnotherPayload()
- providerIsCalledOutsideAnyDatabaseTransaction · method · L164-L179 — @Test void providerIsCalledOutsideAnyDatabaseTransaction()
- retryCreatesLinkedRunAndIncrementsFromTheParentCount · method · L181-L199 — @Test void retryCreatesLinkedRunAndIncrementsFromTheParentCount()
- retryStopsAtTheLimitEvenWhenTheAdapterReportsZeroRetries · method · L201-L212 — @Test void retryStopsAtTheLimitEvenWhenTheAdapterReportsZeroRetries()
- retryReplayIsReturnedBeforeStateChecks · method · L214-L233 — @Test void retryReplayIsReturnedBeforeStateChecks()
- failedRun · method · L235-L249 — private EnterpriseConnectorRun failedRun(String id, int retryCount)
- ImmediateTransactionManager · class · L253-L259 — private static final class ImmediateTransactionManager extends org.springframework.transaction.support.AbstractPlatformTransactionManager
- doGetTransaction · method · L255-L255 — @Override protected Object doGetTransaction()
- doBegin · method · L256-L256 — @Override protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition)
- doCommit · method · L257-L257 — @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status)
- doRollback · method · L258-L258 — @Override protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status)
- connector · method · L261-L277 — private EnterpriseConnector connector()
