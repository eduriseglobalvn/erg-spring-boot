# src/test/java/com/erg/ergspringboot/platform/performance/OpenApiRuntimeSnapshotIntegrationTest.java

- OpenApiRuntimeSnapshotIntegrationTest · class · L24-L94 — @ActiveProfiles("test") @SpringBootTest @AutoConfigureMockMvc class OpenApiRuntimeSnapshotIntegrationTest
- registerPostgres · method · L32-L35 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- committedSnapshotContainsTheRuntimeCanonicalPathsAndMethods · method · L40-L68 — @Test void committedSnapshotContainsTheRuntimeCanonicalPathsAndMethods() throws Exception
- normalizedRuntimeDocumentExactlyMatchesPublishedSnapshot · method · L70-L81 — @Test void normalizedRuntimeDocumentExactlyMatchesPublishedSnapshot() throws Exception
- names · method · L83-L87 — private Set<String> names(JsonNode node)
- methods · method · L89-L93 — private Set<String> methods(JsonNode path)
