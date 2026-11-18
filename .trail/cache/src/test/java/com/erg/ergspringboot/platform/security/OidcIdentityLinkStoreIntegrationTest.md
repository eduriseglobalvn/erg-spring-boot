# src/test/java/com/erg/ergspringboot/platform/security/OidcIdentityLinkStoreIntegrationTest.java

- OidcIdentityLinkStoreIntegrationTest · class · L17-L70 — @ActiveProfiles("test") @SpringBootTest @org.junit.jupiter.api.condition.EnabledIf("postgresProofDatabaseAvailable") class OidcIdentityLinkStoreIntegrationTest
- registerPostgres · method · L22-L25 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- firstSubjectIsPinnedAndAnotherSubjectCannotTakeTheAccountOver · method · L33-L52 — @Test void firstSubjectIsPinnedAndAnotherSubjectCannotTakeTheAccountOver()
- cleanup · method · L54-L57 — private void cleanup()
- postgresProofDatabaseAvailable · method · L59-L69 — static boolean postgresProofDatabaseAvailable()
