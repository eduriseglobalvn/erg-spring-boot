# src/test/java/com/erg/ergspringboot/service/lms/readmodel/LmsClassWorkspaceQueryCountIntegrationTest.java

- LmsClassWorkspaceQueryCountIntegrationTest · class · L29-L173 — @ActiveProfiles("test") @SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true") @Transactional @EnabledIf("postgresProofDatabaseAvailable") class LmsClassWorkspaceQueryCountIntegrationTest
- registerPostgres · method · L35-L38 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- postgresProofDatabaseAvailable · method · L40-L46 — static boolean postgresProofDatabaseAvailable()
- classWorkspaceReadModelKeepsQueryCountBoundedAcrossNestedRows · method · L58-L93 — @Test void classWorkspaceReadModelKeepsQueryCountBoundedAcrossNestedRows()
- seedClassWorkspace · method · L95-L166 — private void seedClassWorkspace(String tenantId, String classId, int studentCount, int assignmentCount)
- installTenantGuc · method · L168-L172 — private void installTenantGuc(String tenantId)
