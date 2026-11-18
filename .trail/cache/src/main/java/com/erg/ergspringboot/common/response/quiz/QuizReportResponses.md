# src/main/java/com/erg/ergspringboot/common/response/quiz/QuizReportResponses.java

- QuizReportResponses · class · L10-L63 — public final class QuizReportResponses
- QuizReportResponses · method · L12-L13 — private QuizReportResponses()
- QuestionAnalyticsResponse · struct · L16-L20 — public record QuestionAnalyticsResponse( String quizVersionId, List<QuestionAnalyticsRow> questions )
- QuestionAnalyticsRow · struct · L22-L32 — public record QuestionAnalyticsRow( String quizVersionQuestionId, String questionKind, long answeredCount, long correctCount, long partialCount, double correctRate, double averageAwardedPoints, double maxPoints )
- AssignmentReportResponse · struct · L35-L49 — public record AssignmentReportResponse( String assignmentId, int totalRecipients, int submittedCount, int inProgressCount, int notStartedCount, int needsReviewCount, double averagePercent, List<StudentProgressRow> students, int page, int size, int totalPages, boolean hasNext )
- StudentProgressRow · struct · L51-L62 — public record StudentProgressRow( String studentUserId, String studentName, String status, int answeredCount, int totalQuestions, Double percentComplete, Double score, Boolean passed, String submittedAt )
