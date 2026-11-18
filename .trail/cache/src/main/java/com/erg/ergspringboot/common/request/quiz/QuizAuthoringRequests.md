# src/main/java/com/erg/ergspringboot/common/request/quiz/QuizAuthoringRequests.java

- QuizAuthoringRequests · class · L10-L83 — public final class QuizAuthoringRequests
- QuizAuthoringRequests · method · L12-L13 — private QuizAuthoringRequests()
- CreateQuizRequest · struct · L15-L24 — public record CreateQuizRequest( String title, String subtitle, String kind, String subjectId, String levelId, String categoryId, List<String> questionIds )
- SaveDraftRequest · struct · L27-L42 — public record SaveDraftRequest( Long docVersion, Map<String, Object> settings, Map<String, Object> playerTemplate, Object tree, String operationId, String idempotencyKey )
- SaveDraftRequest · method · L35-L38 — public SaveDraftRequest(Long docVersion, Map<String, Object> settings, Map<String, Object> playerTemplate, Object tree)
- withIdempotencyKey · method · L39-L41 — public SaveDraftRequest withIdempotencyKey(String key)
- SlideUpsertRequest · struct · L44-L58 — public record SlideUpsertRequest( Long docVersion, String groupId, Map<String, Object> slide, String afterSlideId, String operationId, String idempotencyKey )
- SlideUpsertRequest · method · L52-L54 — public SlideUpsertRequest(Long docVersion, String groupId, Map<String, Object> slide, String afterSlideId)
- withIdempotencyKey · method · L55-L57 — public SlideUpsertRequest withIdempotencyKey(String key)
- ReorderRequest · struct · L60-L74 — public record ReorderRequest( Long docVersion, List<ReorderGroup> groups, String operationId, String idempotencyKey )
- ReorderRequest · method · L66-L68 — public ReorderRequest(Long docVersion, List<ReorderGroup> groups)
- withIdempotencyKey · method · L69-L71 — public ReorderRequest withIdempotencyKey(String key)
- ReorderGroup · struct · L72-L73 — public record ReorderGroup(String groupId, List<String> slideIds)
- PublishRequest · struct · L77-L82 — public record PublishRequest( Long docVersion, String gradingMode, String versionLabel )
