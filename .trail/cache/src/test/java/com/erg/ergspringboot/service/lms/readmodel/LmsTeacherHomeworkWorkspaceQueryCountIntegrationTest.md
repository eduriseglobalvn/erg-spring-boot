# src/test/java/com/erg/ergspringboot/service/lms/readmodel/LmsTeacherHomeworkWorkspaceQueryCountIntegrationTest.java

- LmsTeacherHomeworkWorkspaceQueryCountIntegrationTest · class · L29-L190 — @ActiveProfiles("test") @SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true") @Transactional @EnabledIf("postgresProofDatabaseAvailable") class LmsTeacherHomeworkWorkspaceQueryCountIntegrationTest
- registerPostgres · method · L35-L38 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- postgresProofDatabaseAvailable · method · L40-L46 — static boolean postgresProofDatabaseAvailable()
- backgroundWorkersAreOffSoTheyCannotSkewStatementCounts · method · L61-L65 — @Test void backgroundWorkersAreOffSoTheyCannotSkewStatementCounts()
- teacherHomeworkWorkspaceKeepsQueryCountBoundedAcrossAssignmentsAndAttempts · method · L67-L104 — @Test void teacherHomeworkWorkspaceKeepsQueryCountBoundedAcrossAssignmentsAndAttempts()
- seedTeacherHomeworkWorkspace · method · L106-L183 — private void seedTeacherHomeworkWorkspace( String tenantId, String teacherId, int classCount, int assignmentCount, int attemptsPerSubmittedAssignment )
- installTenantGuc · method · L185-L189 — private void installTenantGuc(String tenantId)
