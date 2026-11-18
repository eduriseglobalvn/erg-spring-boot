# src/main/java/com/erg/ergspringboot/lcms/internal/quiz/assessment/LmsAssessmentCurriculumBridge.java

- LmsAssessmentCurriculumBridge · class · L15-L131 — @Service public class LmsAssessmentCurriculumBridge implements AssessmentCurriculumBridge
- LmsAssessmentCurriculumBridge · method · L22-L30 — public LmsAssessmentCurriculumBridge( CurriculumSubjectRepository subjectRepository, CurriculumLevelRepository levelRepository, CurriculumTopicRepository topicRepository )
- validateQuestionPlacement · method · L32-L35 — @Override public void validateQuestionPlacement(String tenantId, String subjectId, String levelId, String topicId)
- validateQuizPlacement · method · L37-L40 — @Override public void validateQuizPlacement(String tenantId, String subjectId, String levelId, String topicId)
- snapshotForQuiz · method · L42-L67 — @Override public Map<String, Object> snapshotForQuiz(String tenantId, Quiz quiz)
- validatePlacement · method · L69-L115 — private ResolvedPlacement validatePlacement( String tenantId, String subjectId, String levelId, String topicId, boolean requireFullChain )
- ref · method · L117-L123 — private Map<String, Object> ref(String id, String label, String sourceTable)
- blankToNull · method · L125-L127 — private String blankToNull(String value)
- ResolvedPlacement · struct · L129-L130 — private record ResolvedPlacement(CurriculumSubject subject, CurriculumLevel level, CurriculumTopic topic)
