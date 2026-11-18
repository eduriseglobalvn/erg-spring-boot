# src/test/java/com/erg/ergspringboot/content/lifecycle/LifecycleTransitionPolicyTest.java

- LifecycleTransitionPolicyTest · class · L13-L88 — class LifecycleTransitionPolicyTest
- acceptsOnlyTheCanonicalTransitionMatrix · method · L15-L23 — @ParameterizedTest @MethodSource("legalTransitions") void acceptsOnlyTheCanonicalTransitionMatrix( LifecycleState from, LifecycleState to)
- rejectsIllegalTransitions · method · L25-L31 — @ParameterizedTest @MethodSource("illegalTransitions") void rejectsIllegalTransitions(LifecycleState from, LifecycleState to)
- archiveAndReviewRejectionRequireAReason · method · L33-L43 — @Test void archiveAndReviewRejectionRequireAReason()
- validatedQuizPublishIsASeparateInternalBridge · method · L45-L55 — @Test void validatedQuizPublishIsASeparateInternalBridge()
- quizRollbackFromPublishedOrArchivedIsMarkedAsForkOperation · method · L57-L63 — @Test void quizRollbackFromPublishedOrArchivedIsMarkedAsForkOperation()
- legalTransitions · method · L65-L77 — private static Stream<Arguments> legalTransitions()
- illegalTransitions · method · L79-L87 — private static Stream<Arguments> illegalTransitions()
