# src/test/java/com/erg/ergspringboot/service/lms/readmodel/LmsAssignmentProgressWorkspaceQueryCountIntegrationTest.java

- LmsAssignmentProgressWorkspaceQueryCountIntegrationTest · class · L30-L228 — @ActiveProfiles("test") @SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true") @Transactional @EnabledIf("postgresProofDatabaseAvailable") class LmsAssignmentProgressWorkspaceQueryCountIntegrationTest
- registerPostgres · method · L36-L39 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- postgresProofDatabaseAvailable · method · L51-L63 — static boolean postgresProofDatabaseAvailable()
- firstText · method · L65-L72 — private static String firstText(String... values)
- assignmentProgressWorkspaceKeepsQueryCountBoundedAcrossAttempts · method · L74-L116 — @Test void assignmentProgressWorkspaceKeepsQueryCountBoundedAcrossAttempts()
- seedAssignmentProgressWorkspace · method · L118-L221 — private void seedAssignmentProgressWorkspace( String tenantId, String assignmentId, String teacherId, int attemptCount )
- installTenantGuc · method · L223-L227 — private void installTenantGuc(String tenantId)
