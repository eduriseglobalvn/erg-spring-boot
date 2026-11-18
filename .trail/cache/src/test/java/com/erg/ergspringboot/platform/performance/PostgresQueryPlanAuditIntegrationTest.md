# src/test/java/com/erg/ergspringboot/platform/performance/PostgresQueryPlanAuditIntegrationTest.java

- PostgresQueryPlanAuditIntegrationTest · class · L22-L142 — @ActiveProfiles("test") @SpringBootTest @Transactional @EnabledIf("postgresProofDatabaseAvailable") class PostgresQueryPlanAuditIntegrationTest
- registerPostgres · method · L28-L31 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- postgresProofDatabaseAvailable · method · L33-L42 — static boolean postgresProofDatabaseAvailable()
- representativeTenantScopedReadPlansUseExpectedIndexes · method · L47-L86 — @Test void representativeTenantScopedReadPlansUseExpectedIndexes()
- seedPlanData · method · L88-L123 — private void seedPlanData()
- explain · method · L125-L134 — private String explain(String sql)
- assertPlan · method · L136-L141 — private void assertPlan(String plan, String table, String tenantColumn, String... expectedIndexes)
