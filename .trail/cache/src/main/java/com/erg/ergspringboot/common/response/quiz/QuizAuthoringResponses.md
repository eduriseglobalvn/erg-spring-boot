# src/main/java/com/erg/ergspringboot/common/response/quiz/QuizAuthoringResponses.java

- QuizAuthoringResponses · class · L7-L58 — public final class QuizAuthoringResponses
- QuizAuthoringResponses · method · L9-L10 — private QuizAuthoringResponses()
- CreateQuizResponse · struct · L12-L17 — public record CreateQuizResponse( String quizId, String draftId, long docVersion )
- SaveDraftResponse · struct · L19-L22 — public record SaveDraftResponse( long docVersion )
- ValidationResultResponse · struct · L24-L28 — public record ValidationResultResponse( boolean valid, java.util.List<ValidationErrorResponse> errors )
- ValidationErrorResponse · struct · L30-L35 — public record ValidationErrorResponse( String path, String code, String message )
- PublishResponse · struct · L37-L44 — public record PublishResponse( String quizVersionId, String versionLabel, int versionNumber, String packageId, String contentHash )
- ForkResponse · struct · L46-L51 — public record ForkResponse( String draftId, long docVersion, String baseVersionLabel )
- DeleteQuizResponse · struct · L53-L57 — public record DeleteQuizResponse( String quizId, boolean deleted )
