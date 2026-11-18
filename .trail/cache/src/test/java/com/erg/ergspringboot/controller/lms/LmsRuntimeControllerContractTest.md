# src/test/java/com/erg/ergspringboot/controller/lms/LmsRuntimeControllerContractTest.java

- LmsRuntimeControllerContractTest · class · L23-L222 — @ActiveProfiles("test") @SpringBootTest @AutoConfigureMockMvc @EnabledIf("postgresFixtureAvailable") class LmsRuntimeControllerContractTest
- postgresFixtureAvailable · method · L29-L35 — static boolean postgresFixtureAvailable()
- lmsHotPathUsesVersionedEnvelopeAndKeepsAttemptLifecycleIdempotent · method · L40-L148 — @Test void lmsHotPathUsesVersionedEnvelopeAndKeepsAttemptLifecycleIdempotent() throws Exception
- unusedLmsPlaceholderSurfaceIsRemoved · method · L150-L179 — @Test void unusedLmsPlaceholderSurfaceIsRemoved() throws Exception
- lmsReadsOnlyReturnManagedEducationUnitsAndClasses · method · L181-L202 — @Test void lmsReadsOnlyReturnManagedEducationUnitsAndClasses() throws Exception
- lmsEducationUnitsAliasReturnsOnlyManagedEducationUnits · method · L204-L214 — @Test void lmsEducationUnitsAliasReturnsOnlyManagedEducationUnits() throws Exception
- extractString · method · L216-L221 — private String extractString(String json, String marker)
