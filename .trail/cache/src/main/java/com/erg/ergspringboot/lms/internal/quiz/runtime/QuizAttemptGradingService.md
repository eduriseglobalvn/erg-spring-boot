# src/main/java/com/erg/ergspringboot/lms/internal/quiz/runtime/QuizAttemptGradingService.java

- QuizAttemptGradingService · class · L33-L334 — @Service @Transactional(value = "postgresTransactionManager") public class QuizAttemptGradingService
- GradedAttempt · struct · L37-L46 — public record GradedAttempt( BigDecimal score, BigDecimal maxScore, double percent, boolean passed, boolean needsManualGrade, int gradedCount, int totalQuestions )
- QuizAttemptGradingService · method · L57-L69 — public QuizAttemptGradingService( QuizVersionRepository quizVersionRepository, QuizVersionQuestionRepository questionRepository, AttemptAnswerRowRepository answerRowRepository, StudentProgressRepository studentProgressRepository, GradingEngine gradingEngine )
- gradeSubmission · method · L76-L136 — public Optional<GradedAttempt> gradeSubmission( String tenantId, String attemptId, String quizVersionId, Map<String, Object> answersByQuestionId )
- runtimeQuestionIds · method · L139-L146 — @Transactional(value = "postgresTransactionManager", readOnly = true) public java.util.Set<String> runtimeQuestionIds(String quizVersionId)
- gradeManualAnswer · method · L152-L202 — public GradedAttempt gradeManualAnswer( String tenantId, String attemptId, String quizVersionId, String runtimeQuestionId, BigDecimal points, String graderUserId )
- totals · method · L204-L219 — private GradedAttempt totals(String quizVersionId, BigDecimal awardedTotal, BigDecimal maxTotal, boolean anyManual, int gradedCount, int totalQuestions)
- passPercent · method · L222-L227 — double passPercent(String quizVersionId)
- configuredPassPercent · method · L229-L251 — @SuppressWarnings("unchecked") static Double configuredPassPercent(Map<String, Object> runtimeQuiz)
- upsertAnswerRow · method · L253-L282 — private void upsertAnswerRow( String tenantId, String attemptId, QuizVersionQuestion question, Object rawAnswer, GradeResult result, String gradedBy, OffsetDateTime gradedAt, Map<String, AttemptAnswerRow> existingRows, List<AttemptAnswerRow> changedRows )
- projectProgress · method · L288-L333 — @Transactional(value = "postgresTransactionManager", propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW) public void projectProgress( String tenantId, String studentUserId, String studentName, String quizId, String quizTitle, String assignmentId, String classId, String mode, String status, int answeredCount, int totalQuestions, BigDecimal score, Boolean passed, OffsetDateTime startedAt, OffsetDateTime submittedAt )
