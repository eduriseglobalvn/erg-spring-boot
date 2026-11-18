# src/test/java/com/erg/ergspringboot/reporting/internal/ReportAggregateReconciliationStoreIntegrationTest.java

- ReportAggregateReconciliationStoreIntegrationTest · class · L20-L57 — @ActiveProfiles("test") @SpringBootTest @Transactional @EnabledIf("postgresAvailable") class ReportAggregateReconciliationStoreIntegrationTest
- registerPostgres · method · L27-L30 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- postgresAvailable · method · L32-L38 — static boolean postgresAvailable()
- reconcileRunsTheVoidFunctionAndDrainsTheQueueRow · method · L43-L56 — @Test void reconcileRunsTheVoidFunctionAndDrainsTheQueueRow()
