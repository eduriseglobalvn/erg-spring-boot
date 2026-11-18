# src/main/java/com/erg/ergspringboot/lcms/quiz/authoring/QuizQuestionLinkService.java

- QuizQuestionLinkService · class · L13-L101 — @Service public class QuizQuestionLinkService
- QuizQuestionLinkService · method · L20-L28 — public QuizQuestionLinkService( QuizQuestionRepository quizQuestionRepository, QuestionRepository questionRepository, JdbcTemplate jdbcTemplate )
- syncManualQuestionIds · method · L30-L35 — public List<String> syncManualQuestionIds(String tenantId, String quizId, List<String> questionIds)
- syncManualQuestionLinks · method · L37-L60 — public List<String> syncManualQuestionLinks(String tenantId, String quizId, List<QuestionLinkInput> questionLinks)
- deleteExistingLinks · method · L62-L68 — private void deleteExistingLinks(String tenantId, String quizId)
- cleanQuestionLinks · method · L70-L97 — private List<QuestionLinkInput> cleanQuestionLinks(String tenantId, List<QuestionLinkInput> questionLinks)
- QuestionLinkInput · struct · L99-L100 — public record QuestionLinkInput(String questionId, Map<String, Object> settings, java.math.BigDecimal points)
