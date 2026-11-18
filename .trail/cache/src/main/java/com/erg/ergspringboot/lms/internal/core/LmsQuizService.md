# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsQuizService.java

- LmsQuizService · class · L9-L22 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class LmsQuizService
- LmsQuizService · method · L15-L17 — public LmsQuizService(QuizRepository repository)
- findByTenantIdAndId · method · L19-L21 — public Optional<Quiz> findByTenantIdAndId(String tenantId, String id)
