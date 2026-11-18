# src/test/java/com/erg/ergspringboot/platform/security/TenantRlsIsolationIntegrationTest.java

- TenantRlsIsolationIntegrationTest · class · L21-L226 — @ActiveProfiles("test") @SpringBootTest @Transactional @org.junit.jupiter.api.condition.EnabledIf("postgresProofDatabaseAvailable") class TenantRlsIsolationIntegrationTest
- registerPostgres · method · L27-L30 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- questionBankRowsAreVisibleOnlyToTheCurrentTenant · method · L35-L49 — @Test void questionBankRowsAreVisibleOnlyToTheCurrentTenant()
- currentTenantCannotInsertAnotherTenantsRow · method · L51-L61 — @Test void currentTenantCannotInsertAnotherTenantsRow()
- legacyUserTableIsIsolatedForANonOwnerRuntimeRole · method · L63-L77 — @Test void legacyUserTableIsIsolatedForANonOwnerRuntimeRole()
- bearerSessionLookupUsesTenantRlsForANonOwnerRuntimeRole · method · L79-L95 — @Test void bearerSessionLookupUsesTenantRlsForANonOwnerRuntimeRole()
- count · method · L97-L104 — private long count(java.sql.Connection connection) throws java.sql.SQLException
- insertSubject · method · L106-L111 — private void insertSubject(java.sql.Connection connection, String id, String tenantId) throws java.sql.SQLException
- countUsers · method · L113-L121 — private long countUsers(java.sql.Connection connection) throws java.sql.SQLException
- insertUser · method · L123-L129 — private void insertUser(java.sql.Connection connection, String id, String tenantId) throws java.sql.SQLException
- insertSession · method · L131-L142 — private void insertSession( java.sql.Connection connection, String id, String userId, String tenantId, String accessTokenHash ) throws java.sql.SQLException
- countSessions · method · L144-L158 — private long countSessions( java.sql.Connection connection, String accessTokenHash, String tenantId ) throws java.sql.SQLException
- assertConstrainedRuntimeRole · method · L160-L181 — private void assertConstrainedRuntimeRole( java.sql.Connection connection, String role, String table ) throws java.sql.SQLException
- readGuc · method · L183-L191 — private String readGuc(java.sql.Connection connection, String key) throws java.sql.SQLException
- assumeRuntimeRole · method · L193-L196 — private void assumeRuntimeRole(java.sql.Connection connection, String role) throws java.sql.SQLException
- assumeRuntimeRole · method · L198-L203 — private void assumeRuntimeRole(java.sql.Connection connection, String role, String table) throws java.sql.SQLException
- execute · method · L205-L213 — private void execute(java.sql.Connection connection, String sql, String... values) throws java.sql.SQLException
- postgresProofDatabaseAvailable · method · L215-L225 — static boolean postgresProofDatabaseAvailable()
