# src/main/java/com/erg/ergspringboot/common/response/quiz/QuizWorkspaceResponses.java

- QuizWorkspaceResponses · class · L11-L80 — public final class QuizWorkspaceResponses
- QuizWorkspaceResponses · method · L13-L14 — private QuizWorkspaceResponses()
- QuizWorkspaceResponse · struct · L16-L23 — public record QuizWorkspaceResponse( String tenantId, QuizSummaryPageResponse quizzes, List<QuestionBankOptionResponse> subjects, List<QuestionBankOptionResponse> levels, List<QuestionBankOptionResponse> categories )
- QuizSummaryPageResponse · struct · L25-L34 — public record QuizSummaryPageResponse( List<QuizSummaryResponse> items, int page, int size, long totalItems, int totalPages, boolean hasNext, boolean hasPrevious )
- QuizSummaryResponse · struct · L36-L49 — public record QuizSummaryResponse( String id, String title, String subtitle, String kind, String status, String subjectId, String levelId, String categoryId, String currentVersionLabel, int questionCount, String updatedAt )
- QuizDraftDocumentResponse · struct · L51-L61 — public record QuizDraftDocumentResponse( String quizId, String draftId, int docVersion, String baseVersionLabel, String updatedAt, String settings, String playerTemplate, String tree )
- QuizVersionHistoryResponse · struct · L63-L67 — public record QuizVersionHistoryResponse( String quizId, List<QuizVersionSummaryResponse> items )
- QuizVersionSummaryResponse · struct · L69-L79 — public record QuizVersionSummaryResponse( String id, String versionLabel, int versionNumber, String gradingMode, String contentHash, String publishedBy, String publishedAt, boolean isActive )
