# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/authoring/QuizDraftRepository.java

- QuizDraftRepository · interface · L7-L12 — public interface QuizDraftRepository extends JpaRepository<QuizDraft, String>
- findByIdAndTenantId · method · L9-L9 — Optional<QuizDraft> findByIdAndTenantId(String id, String tenantId);
- findFirstByQuizIdAndTenantIdOrderByUpdatedAtDesc · method · L11-L11 — Optional<QuizDraft> findFirstByQuizIdAndTenantIdOrderByUpdatedAtDesc(String quizId, String tenantId);
