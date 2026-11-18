# src/test/java/com/erg/ergspringboot/lms/LmsAttemptPolicyContractTest.java

- LmsAttemptPolicyContractTest · class · L44-L232 — class LmsAttemptPolicyContractTest
- setUp · method · L58-L64 — @BeforeEach void setUp()
- startDerivesPackageAndPolicyFromServerAndReturnsSnapshot · method · L66-L95 — @Test void startDerivesPackageAndPolicyFromServerAndReturnsSnapshot()
- offlinePolicyDefaultsToDenyAndRejectsClientFirstPackages · method · L97-L121 — @Test void offlinePolicyDefaultsToDenyAndRejectsClientFirstPackages()
- startRejectsClientPackageHashWhenItDoesNotMatchPublishedPackage · method · L123-L135 — @Test void startRejectsClientPackageHashWhenItDoesNotMatchPublishedPackage()
- submitUsesServerTimeInsteadOfClientSubmittedAtForExpiry · method · L137-L154 — @Test void submitUsesServerTimeInsteadOfClientSubmittedAtForExpiry()
- submitWithSameIdempotencyKeyReplaysPersistedResultWithoutRegrading · method · L156-L179 — @Test void submitWithSameIdempotencyKeyReplaysPersistedResultWithoutRegrading()
- assignment · method · L181-L190 — private Assignment assignment()
- quiz · method · L192-L198 — private Quiz quiz()
- packageEntity · method · L200-L212 — private QuizPackage packageEntity()
- attempt · method · L214-L227 — private Attempt attempt()
- access · method · L229-L231 — private UserAccessContext access()
