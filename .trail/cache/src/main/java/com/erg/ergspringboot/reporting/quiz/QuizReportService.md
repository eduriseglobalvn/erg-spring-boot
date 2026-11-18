# src/main/java/com/erg/ergspringboot/reporting/quiz/QuizReportService.java

- QuizReportService · class · L28-L173 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class QuizReportService
- QuizReportService · method · L40-L48 — public QuizReportService( AttemptAnswerRowRepository answerRowRepository, StudentProgressRepository studentProgressRepository, QuizVersionRepository quizVersionRepository )
- questionAnalytics · method · L51-L58 — @Cacheable(cacheNames = "quizQuestionAnalytics", key = "{#tenantId, #quizId}") public QuestionAnalyticsResponse questionAnalytics(String tenantId, String quizId)
- questionAnalyticsByVersion · method · L60-L67 — @Cacheable(cacheNames = "quizQuestionAnalytics", key = "{#tenantId, #quizVersionId}") public QuestionAnalyticsResponse questionAnalyticsByVersion(String tenantId, String quizVersionId)
- assignmentReport · method · L70-L73 — @Cacheable(cacheNames = "quizAssignmentReport", key = "{#tenantId, #assignmentId}") public AssignmentReportResponse assignmentReport(String tenantId, String assignmentId)
- assignmentReport · method · L75-L105 — @Cacheable(cacheNames = "quizAssignmentReport", key = "{#tenantId, #assignmentId, #page, #size}") public AssignmentReportResponse assignmentReport( String tenantId, String assignmentId, Integer page, Integer size)
- assignmentReport · method · L108-L130 — public AssignmentReportResponse assignmentReport( String tenantId, String assignmentId, AssignmentProgressFilter filter)
- isSubmitted · method · L132-L132 — private boolean isSubmitted(StudentProgress row)
- isInProgress · method · L133-L133 — private boolean isInProgress(StudentProgress row)
- isNeedsReview · method · L134-L134 — private boolean isNeedsReview(StudentProgress row)
- averageScore · method · L135-L138 — private double averageScore(List<StudentProgress> rows)
- toRow · method · L140-L154 — private QuestionAnalyticsRow toRow(QuestionAnalyticsProjection projection)
- toProgressRow · method · L156-L168 — private StudentProgressRow toProgressRow(StudentProgress row)
- doubleValue · method · L170-L172 — private double doubleValue(BigDecimal value)
