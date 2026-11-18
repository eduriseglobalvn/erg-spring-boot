# src/test/java/com/erg/ergspringboot/platform/security/TenantRlsMatrixIntegrationTest.java

- TenantRlsMatrixIntegrationTest · class · L20-L103 — @ActiveProfiles("test") @JdbcTest @AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE) class TenantRlsMatrixIntegrationTest
- registerPostgres · method · L25-L28 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- everyTenantTableHasStrictReadAndWritePolicy · method · L32-L40 — @Test void everyTenantTableHasStrictReadAndWritePolicy() throws Exception
- catalogGateDetectsANewTenantTableWithoutPolicy · method · L42-L55 — @Test void catalogGateDetectsANewTenantTableWithoutPolicy() throws Exception
- tenantPolicyGaps · method · L57-L96 — private List<String> tenantPolicyGaps(Connection connection) throws Exception
- execute · method · L98-L102 — private void execute(Connection connection, String sql) throws Exception
