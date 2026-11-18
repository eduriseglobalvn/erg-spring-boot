# src/test/java/com/erg/ergspringboot/config/persistence/DemoSeedPurgeMigrationIntegrationTest.java

- DemoSeedPurgeMigrationIntegrationTest · class · L17-L123 — @Testcontainers(disabledWithoutDocker = true) class DemoSeedPurgeMigrationIntegrationTest
- freshInstallWithFlagRemovesDemoRowsAndKeepsSystemAccounts · method · L41-L60 — @Test void freshInstallWithFlagRemovesDemoRowsAndKeepsSystemAccounts() throws Exception
- defaultLeavesDemoRowsUntouched · method · L62-L72 — @Test void defaultLeavesDemoRowsUntouched() throws Exception
- flagOnADatabaseWithRealUsersFailsWithoutDeleting · method · L74-L93 — @Test void flagOnADatabaseWithRealUsersFailsWithoutDeleting() throws Exception
- flyway · method · L95-L104 — private static Flyway flyway(String url, boolean purge)
- database · method · L106-L111 — private static String database(String name) throws Exception
- connect · method · L113-L115 — private static Connection connect(String url) throws Exception
- number · method · L117-L122 — private static long number(java.sql.Statement statement, String sql) throws Exception
