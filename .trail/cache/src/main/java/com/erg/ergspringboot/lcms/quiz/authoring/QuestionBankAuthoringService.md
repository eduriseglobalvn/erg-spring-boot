# src/main/java/com/erg/ergspringboot/lcms/quiz/authoring/QuestionBankAuthoringService.java

- QuestionBankAuthoringService · class · L22-L203 — @Service @Transactional(value = "postgresTransactionManager") public class QuestionBankAuthoringService
- QuestionBankAuthoringService · method · L32-L40 — public QuestionBankAuthoringService( QuestionRepository questionRepository, QuestionTypeRepository questionTypeRepository, AssessmentCurriculumBridge assessmentCurriculumBridge )
- create · method · L42-L55 — @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace"}, allEntries = true) public SaveQuestionResponse create(String tenantId, String userId, SaveQuestionRequest request)
- update · method · L57-L65 — @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace"}, allEntries = true) public SaveQuestionResponse update(String tenantId, String questionId, SaveQuestionRequest request)
- archive · method · L67-L79 — @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace"}, allEntries = true) public DeleteQuestionResponse archive(String tenantId, String questionId)
- apply · method · L81-L101 — private void apply(Question question, SaveQuestionRequest request)
- validateRequired · method · L103-L117 — private void validateRequired(String tenantId, SaveQuestionRequest request)
- scope · method · L119-L128 — private ContentScope scope(SaveQuestionRequest request)
- normalizeType · method · L130-L133 — private String normalizeType(String value)
- requireQuestionType · method · L135-L141 — private String requireQuestionType(String value)
- normalizeDifficulty · method · L143-L153 — private String normalizeDifficulty(String value)
- normalizeStatus · method · L155-L165 — private String normalizeStatus(String value)
- cleanTags · method · L167-L176 — private List<String> cleanTags(List<String> tags)
- cleanChoices · method · L178-L190 — private List<QuestionChoice> cleanChoices(List<QuestionChoice> choices)
- required · method · L192-L198 — private String required(String value, String message)
- blankToNull · method · L200-L202 — private String blankToNull(String value)
