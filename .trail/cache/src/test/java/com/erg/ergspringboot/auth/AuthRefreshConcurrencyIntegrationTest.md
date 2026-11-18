# src/test/java/com/erg/ergspringboot/auth/AuthRefreshConcurrencyIntegrationTest.java

- AuthRefreshConcurrencyIntegrationTest · class · L25-L166 — @ActiveProfiles("test") @SpringBootTest @org.junit.jupiter.api.condition.EnabledIf("postgresProofDatabaseAvailable") class AuthRefreshConcurrencyIntegrationTest
- registerPostgres · method · L30-L33 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- secondRefreshLockWaitsThenSeesRotatedHash · method · L44-L84 — @Test void secondRefreshLockWaitsThenSeesRotatedHash() throws Exception
- replayedRefreshTokenRevocationAndSecurityEventSurviveTheRejectedRequest · method · L86-L123 — @Test void replayedRefreshTokenRevocationAndSecurityEventSurviveTheRejectedRequest() throws Exception
- count · method · L125-L133 — private long count(Connection connection, String sql, String value) throws Exception
- lock · method · L135-L144 — private boolean lock(Connection connection, String hash) throws Exception
- execute · method · L146-L153 — private void execute(Connection connection, String sql, String... values) throws Exception
- postgresProofDatabaseAvailable · method · L155-L165 — static boolean postgresProofDatabaseAvailable()
