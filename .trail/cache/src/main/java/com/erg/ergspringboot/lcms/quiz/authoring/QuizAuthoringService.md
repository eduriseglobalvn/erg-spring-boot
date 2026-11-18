# src/main/java/com/erg/ergspringboot/lcms/quiz/authoring/QuizAuthoringService.java

- QuizAuthoringService · class · L27-L170 — @Service @Transactional(value = "postgresTransactionManager") public class QuizAuthoringService
- QuizAuthoringService · method · L41-L53 — public QuizAuthoringService( UserRepository userRepository, QuizRepository quizRepository, QuizDraftRepository quizDraftRepository, QuizQuestionLinkService quizQuestionLinkService, AssessmentCurriculumBridge assessmentCurriculumBridge )
- create · method · L55-L110 — @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace"}, allEntries = true) public CreateQuizResponse create(String tenantId, String userId, String idempotencyKey, CreateQuizRequest request)
- delete · method · L112-L122 — @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace", "quizRuntimePackage"}, allEntries = true) public DeleteQuizResponse delete(String tenantId, String quizId)
- currentDocVersion · method · L124-L131 — private long currentDocVersion(Quiz quiz, String tenantId)
- normalizedKind · method · L133-L143 — private String normalizedKind(String kind)
- blankToNull · method · L145-L147 — private String blankToNull(String value)
- requireAuthorUser · method · L149-L158 — private String requireAuthorUser(String tenantId, String userId)
- cleanQuestionIds · method · L160-L169 — private List<String> cleanQuestionIds(List<String> questionIds)
