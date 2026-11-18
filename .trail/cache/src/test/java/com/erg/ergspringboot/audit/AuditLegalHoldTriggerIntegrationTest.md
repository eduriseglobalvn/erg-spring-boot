# src/test/java/com/erg/ergspringboot/audit/AuditLegalHoldTriggerIntegrationTest.java

- AuditLegalHoldTriggerIntegrationTest · class · L18-L89 — @Testcontainers(disabledWithoutDocker = true) class AuditLegalHoldTriggerIntegrationTest
- migrate · method · L27-L35 — @BeforeAll static void migrate()
- legalHoldCanBeToggledButOtherColumnsStayImmutable · method · L37-L51 — @Test void legalHoldCanBeToggledButOtherColumnsStayImmutable() throws Exception
- retentionDeletesOnlyExpiredRowsThatAreNotOnHold · method · L53-L76 — @Test void retentionDeletesOnlyExpiredRowsThatAreNotOnHold() throws Exception
- insert · method · L78-L84 — private void insert(Statement statement, String id, String retentionUntil) throws Exception
- connection · method · L86-L88 — private Connection connection() throws Exception
