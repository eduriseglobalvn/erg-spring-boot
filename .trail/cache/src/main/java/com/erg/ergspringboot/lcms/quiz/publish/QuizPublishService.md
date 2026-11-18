# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuizPublishService.java

- QuizPublishService · class · L50-L341 — @Service public class QuizPublishService
- QuizPublishService · method · L71-L102 — @Autowired public QuizPublishService( QuizRepository quizRepository, QuestionRepository bankQuestionRepository, QuizQuestionRepository quizQuestionRepository, QuizDraftRepository quizDraftRepository, QuizVersionRepository quizVersionRepository, QuizVersionSectionRepository sectionRepository, QuizVersionQuestionRepository versionQuestionRepository, QuizPackageRepository packageRepository, QuizCompileService compileService, QuizValidationService validationService, QuizPackageSigner packageSigner, AssessmentCurriculumBridge assessmentCurriculumBridge, ObjectMapper objectMapper, CacheManager cacheManager, ContentLifecyclePort lifecycle )
- validate · method · L104-L112 — @Transactional(value = "postgresTransactionManager", readOnly = true) public ValidationResultResponse validate(String tenantId, String quizId)
- publish · method · L114-L205 — @Transactional(value = "postgresTransactionManager") public PublishResponse publish(String tenantId, String quizId, String userId, String idempotencyKey, PublishRequest request)
- fork · method · L207-L234 — @Transactional(value = "postgresTransactionManager") public ForkResponse fork(String tenantId, String quizId, String versionId, String userId)
- persistSections · method · L236-L265 — private void persistSections(String tenantId, String versionId, CompiledQuiz compiled)
- snapshot · method · L267-L277 — private Map<String, Object> snapshot(QuizDraft draft, Map<String, Object> curriculumSnapshot)
- latestDraft · method · L279-L282 — private QuizDraft latestDraft(String tenantId, String quizId)
- assertDocVersion · method · L286-L293 — private void assertDocVersion(QuizDraft draft, Long requestedDocVersion)
- gradingModeFor · method · L296-L300 — private String gradingModeFor(Quiz quiz, String requested)
- normalizeGradingMode · method · L302-L312 — private String normalizeGradingMode(String gradingMode)
- resolveLabel · method · L314-L317 — private String resolveLabel(String requested, int versionNumber)
- toErrorResponse · method · L319-L321 — private ValidationErrorResponse toErrorResponse(ValidationError error)
- blankToNull · method · L323-L325 — private String blankToNull(String value)
- ValidationFailedException · class · L328-L340 — public static final class ValidationFailedException extends ApiException
- ValidationFailedException · method · L331-L335 — public ValidationFailedException(List<ValidationError> errors)
- errors · method · L337-L339 — public List<ValidationError> errors()
