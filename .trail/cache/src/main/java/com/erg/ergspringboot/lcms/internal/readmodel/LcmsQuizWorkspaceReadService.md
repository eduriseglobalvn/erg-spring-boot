# src/main/java/com/erg/ergspringboot/lcms/internal/readmodel/LcmsQuizWorkspaceReadService.java

- LcmsQuizWorkspaceReadService · class · L39-L276 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class LcmsQuizWorkspaceReadService
- LcmsQuizWorkspaceReadService · method · L56-L72 — public LcmsQuizWorkspaceReadService( QuizRepository quizRepository, QuizDraftRepository quizDraftRepository, QuizVersionRepository quizVersionRepository, CurriculumSubjectRepository subjectRepository, CurriculumLevelRepository levelRepository, CurriculumTopicRepository topicRepository, ObjectMapper objectMapper )
- quizVersions · method · L74-L85 — public QuizVersionHistoryResponse quizVersions(String tenantId, String quizId)
- toVersionSummary · method · L87-L98 — private QuizVersionSummaryResponse toVersionSummary(QuizVersion version)
- quizWorkspace · method · L100-L155 — @Cacheable( cacheNames = "lcmsQuizWorkspace", key = "{#tenantId, #search, #subjectId, #levelId, #categoryId, #status, #kind, #page, #size}" ) public QuizWorkspaceResponse quizWorkspace( String tenantId, String search, String subjectId, String levelId, String categoryId, String status, String kind, Integer page, Integer size )
- quizDraft · method · L157-L170 — public QuizDraftDocumentResponse quizDraft(String tenantId, String quizId)
- quizSummaries · method · L172-L203 — private Page<QuizSummaryProjection> quizSummaries( String tenantId, String search, String subjectId, String levelId, String categoryId, String status, String kind, PageRequest pageRequest )
- toSummary · method · L205-L219 — private QuizSummaryResponse toSummary(QuizSummaryProjection projection)
- options · method · L221-L233 — private List<QuestionBankOptionResponse> options(List<QuestionBankOptionProjection> options, Map<String, List<String>> categoryIdsByOptionId)
- cleanStrings · method · L235-L243 — private List<String> cleanStrings(List<String> values)
- blankToDefault · method · L245-L248 — private String blankToDefault(String value, String fallback)
- toJson · method · L250-L255 — private String toJson(Object value)
- safePage · method · L257-L259 — private int safePage(Integer page)
- safeSize · method · L261-L266 — private int safeSize(Integer size)
- normalized · method · L268-L271 — private String normalized(String value)
- blankToNull · method · L273-L275 — private String blankToNull(String value)
