# src/test/java/com/erg/ergspringboot/platform/security/TenantGucApplierIntegrationTest.java

- TenantGucApplierIntegrationTest · class · L25-L91 — @ActiveProfiles("test") @SpringBootTest @Transactional @EnabledIf("postgresProofDatabaseAvailable") class TenantGucApplierIntegrationTest
- registerPostgres · method · L31-L34 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- appliesTenantUserPortalAsTransactionLocalGucs · method · L39-L48 — @Test void appliesTenantUserPortalAsTransactionLocalGucs()
- readingUnsetGucDoesNotErrorWhenMissingFlagUsed · method · L50-L56 — @Test void readingUnsetGucDoesNotErrorWhenMissingFlagUsed()
- readGuc · method · L58-L67 — private String readGuc(java.sql.Connection connection, String key) throws java.sql.SQLException
- postgresProofDatabaseAvailable · method · L69-L81 — static boolean postgresProofDatabaseAvailable()
- firstText · method · L83-L90 — private static String firstText(String... values)
