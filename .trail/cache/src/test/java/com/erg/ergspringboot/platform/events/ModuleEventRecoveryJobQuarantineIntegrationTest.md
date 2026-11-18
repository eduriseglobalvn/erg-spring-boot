# src/test/java/com/erg/ergspringboot/platform/events/ModuleEventRecoveryJobQuarantineIntegrationTest.java

- ModuleEventRecoveryJobQuarantineIntegrationTest · class · L29-L105 — @Testcontainers(disabledWithoutDocker = true) class ModuleEventRecoveryJobQuarantineIntegrationTest
- migrate · method · L41-L46 — @BeforeAll static void migrate()
- clean · method · L48-L53 — @BeforeEach void clean()
- exhaustedFailedPublicationsAreQuarantinedAndCounted · method · L55-L71 — @Test void exhaustedFailedPublicationsAreQuarantinedAndCounted()
- recoverySkipsWhileAnotherInstanceHoldsTheClusterLock · method · L73-L89 — @Test void recoverySkipsWhileAnotherInstanceHoldsTheClusterLock() throws Exception
- job · method · L91-L94 — private ModuleEventRecoveryJob job(FailedEventPublications failed, SimpleMeterRegistry registry)
- insertPublication · method · L96-L104 — private UUID insertPublication(String status, int attempts)
