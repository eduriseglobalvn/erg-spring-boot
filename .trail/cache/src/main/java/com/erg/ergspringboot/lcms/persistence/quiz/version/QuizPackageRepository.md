# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/version/QuizPackageRepository.java

- QuizPackageRepository · interface · L7-L14 — public interface QuizPackageRepository extends JpaRepository<QuizPackage, String>
- findByIdAndTenantId · method · L9-L9 — Optional<QuizPackage> findByIdAndTenantId(String id, String tenantId);
- findByQuizVersionId · method · L11-L11 — Optional<QuizPackage> findByQuizVersionId(String quizVersionId);
- findByQuizVersionIdAndTenantId · method · L13-L13 — Optional<QuizPackage> findByQuizVersionIdAndTenantId(String quizVersionId, String tenantId);
