# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/QuizQuestionRepository.java

- QuizQuestionRepository · interface · L11-L36 — public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, String>
- findByTenantIdAndQuizIdOrderByOrderIndexAsc · method · L13-L13 — List<QuizQuestion> findByTenantIdAndQuizIdOrderByOrderIndexAsc(String tenantId, String quizId);
- deleteByTenantIdAndQuizId · method · L15-L16 — @Modifying void deleteByTenantIdAndQuizId(String tenantId, String quizId);
- countUsageByQuestionIds · method · L18-L35 — @Query( value = """ select link.question_id as questionId, count(distinct link.quiz_id) as usageCount from lms_quiz_questions link join lms_quizzes quiz on quiz.id = link.quiz_id and quiz.tenant_id = link.tenant_id where link.tenant_id = :tenantId and quiz.deleted_at is null and link.question_id in (:questionIds) group by link.question_id """, nativeQuery = true ) List<QuestionUsageCountProjection> countUsageByQuestionIds( @Param("tenantId") String tenantId, @Param("questionIds") List<String> questionIds );
