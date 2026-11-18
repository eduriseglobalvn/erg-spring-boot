# src/main/java/com/erg/ergspringboot/lms/internal/quiz/runtime/QuizRuntimePackageService.java

- QuizRuntimePackageService · class · L27-L166 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class QuizRuntimePackageService
- QuizRuntimePackageService · method · L36-L42 — public QuizRuntimePackageService( QuizPackageRepository packageRepository, QuizVersionRepository quizVersionRepository )
- activePackage · method · L45-L54 — @Cacheable( cacheNames = "quizRuntimePackage", key = "#tenantId + ':' + #quizId", sync = true ) public Optional<QuizPackageResponse> activePackage(String tenantId, String quizId)
- activePackageEntity · method · L56-L59 — public Optional<QuizPackage> activePackageEntity(String tenantId, String quizId)
- packageEntityForVersion · method · L62-L66 — public Optional<QuizPackage> packageEntityForVersion(String tenantId, String quizId, String quizVersionId)
- packageEntityById · method · L69-L71 — public Optional<QuizPackage> packageEntityById(String tenantId, String packageId)
- packageForVersion · method · L73-L78 — public Optional<QuizPackageResponse> packageForVersion(String tenantId, String quizId, String quizVersionId)
- withoutAnswerKey · method · L81-L85 — public static QuizPackageResponse withoutAnswerKey(QuizPackageResponse response)
- toResponse · method · L87-L147 — @SuppressWarnings("unchecked") private QuizPackageResponse toResponse(String quizId, QuizVersion version, QuizPackage pkg)
- sections · method · L149-L156 — @SuppressWarnings("unchecked") private List<Object> sections(Map<String, Object> runtimeQuiz)
- stringValue · method · L158-L165 — @SuppressWarnings("unchecked") private String stringValue(Object holder, String field)
