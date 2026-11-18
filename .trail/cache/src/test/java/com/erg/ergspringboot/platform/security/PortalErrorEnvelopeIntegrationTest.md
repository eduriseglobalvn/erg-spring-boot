# src/test/java/com/erg/ergspringboot/platform/security/PortalErrorEnvelopeIntegrationTest.java

- PortalErrorEnvelopeIntegrationTest · class · L20-L67 — @ActiveProfiles("test") @SpringBootTest @AutoConfigureMockMvc class PortalErrorEnvelopeIntegrationTest
- registerPostgres · method · L25-L28 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- protectedPortalRoutesShareTheAuthenticationErrorContract · method · L32-L51 — @ParameterizedTest @ValueSource(strings = { "/api/v1/lms/assignments", "/api/v1/lcms/questions", "/api/v1/crm/seo/missing/schools", "/api/v1/curriculum/tree", "/api/v1/users/me" }) void protectedPortalRoutesShareTheAuthenticationErrorContract(String path) throws Exception
- publicAuthValidationUsesTheSameStableEnvelope · method · L53-L66 — @org.junit.jupiter.api.Test void publicAuthValidationUsesTheSameStableEnvelope() throws Exception
