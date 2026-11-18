# src/test/java/com/erg/ergspringboot/lms/LmsAttemptFlowIntegrationTest.java

- LmsAttemptFlowIntegrationTest · class · L42-L203 — @ActiveProfiles("test") @SpringBootTest(properties = "erg.quiz.media.signing-secret=lms-attempt-flow-test-signing-secret-0123456789") @Transactional @EnabledIf("postgresAvailable") class LmsAttemptFlowIntegrationTest
- registerPostgres · method · L49-L52 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- postgresAvailable · method · L54-L60 — static boolean postgresAvailable()
- learnerLinkedByAuthUserIdStartsAndSubmitsWhileOtherLearnerIsForbidden · method · L68-L91 — @Test void learnerLinkedByAuthUserIdStartsAndSubmitsWhileOtherLearnerIsForbidden()
- singleInProgressIndexRejectsASecondConcurrentAttempt · method · L93-L100 — @Test void singleInProgressIndexRejectsASecondConcurrentAttempt()
- expirySweepFindsAndClosesAnAttemptPastItsDuration · method · L102-L119 — @Test void expirySweepFindsAndClosesAnAttemptPastItsDuration()
- pagedRosterAppliesClassAndUnitScopeInSql · method · L121-L135 — @Test void pagedRosterAppliesClassAndUnitScopeInSql()
- staleIdsForThisTenant · method · L137-L140 — private List<String> staleIdsForThisTenant(OffsetDateTime now)
- inProgress · method · L142-L153 — private Attempt inProgress(String id)
- seed · method · L155-L194 — private void seed()
- student · method · L196-L202 — private Student student(String id, String authUserId, String code)
