# src/test/java/com/erg/ergspringboot/config/persistence/RuntimeDatabaseRoleGuardIntegrationTest.java

- RuntimeDatabaseRoleGuardIntegrationTest · class · L14-L82 — @Testcontainers(disabledWithoutDocker = true) class RuntimeDatabaseRoleGuardIntegrationTest
- createRoles · method · L25-L38 — @BeforeAll static void createRoles() throws Exception
- restrictedRuntimeRolePasses · method · L40-L45 — @Test void restrictedRuntimeRolePasses() throws Exception
- superuserOwnerIsRejected · method · L47-L54 — @Test void superuserOwnerIsRejected() throws Exception
- bypassRlsRoleIsRejected · method · L56-L61 — @Test void bypassRlsRoleIsRejected() throws Exception
- tableOwnerAndInheritedOwnerAreRejected · method · L63-L73 — @Test void tableOwnerAndInheritedOwnerAreRejected() throws Exception
- ownerConnection · method · L75-L77 — private static Connection ownerConnection() throws Exception
- connectionAs · method · L79-L81 — private static Connection connectionAs(String role) throws Exception
