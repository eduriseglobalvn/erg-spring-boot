# src/test/java/com/erg/ergspringboot/lcms/internal/quiz/assessment/LmsAssessmentCurriculumBridgeTest.java

- LmsAssessmentCurriculumBridgeTest · class · L22-L128 — @ExtendWith(MockitoExtension.class) class LmsAssessmentCurriculumBridgeTest
- validateQuestionPlacementAcceptsTopicInsideLevelInsideSubjectForTenant · method · L34-L42 — @Test void validateQuestionPlacementAcceptsTopicInsideLevelInsideSubjectForTenant()
- validateQuestionPlacementRejectsTopicOutsideLevel · method · L44-L54 — @Test void validateQuestionPlacementRejectsTopicOutsideLevel()
- validateQuestionPlacementRejectsLevelOutsideSubject · method · L56-L65 — @Test void validateQuestionPlacementRejectsLevelOutsideSubject()
- validateQuestionPlacementRejectsCrossTenantSubject · method · L67-L75 — @Test void validateQuestionPlacementRejectsCrossTenantSubject()
- snapshotForQuizUsesLegacyLmsRefsUntilCanonicalCurriculumIsReady · method · L77-L97 — @Test void snapshotForQuizUsesLegacyLmsRefsUntilCanonicalCurriculumIsReady()
- bridge · method · L99-L101 — private LmsAssessmentCurriculumBridge bridge()
- subject · method · L103-L109 — private CurriculumSubject subject(String tenantId, String id, String name)
- level · method · L111-L118 — private CurriculumLevel level(String tenantId, String id, String subjectId, String name)
- topic · method · L120-L127 — private CurriculumTopic topic(String tenantId, String id, String levelId, String name)
