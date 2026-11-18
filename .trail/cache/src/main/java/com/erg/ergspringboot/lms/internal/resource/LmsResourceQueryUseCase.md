# src/main/java/com/erg/ergspringboot/lms/internal/resource/LmsResourceQueryUseCase.java

- LmsResourceQueryUseCase · class · L26-L94 — @Service public class LmsResourceQueryUseCase
- LmsResourceQueryUseCase · method · L34-L37 — public LmsResourceQueryUseCase(LmsQuizService quizzes, QuizRuntimePackageService packages, LmsAssignmentAccessPolicy policy, LmsCallerPermissions permissions)
- getQuizPackage · method · L39-L41 — public QuizPackageResponse getQuizPackage(String quizId, UserAccessContext access)
- getQuizPackage · method · L43-L52 — public QuizPackageResponse getQuizPackage(String quizId, String assignmentId, UserAccessContext access)
- getQuiz · method · L54-L54 — public QuizDetailResponse getQuiz(String quizId, UserAccessContext access)
- learnerPackage · method · L56-L77 — private QuizPackageResponse learnerPackage(String tenant, Quiz quiz, String assignmentId, UserAccessContext access)
- legacy · method · L79-L88 — private QuizPackageResponse legacy(Quiz quiz)
- tenant · method · L90-L90 — private String tenant(String value)
- blank · method · L91-L91 — private String blank(String value)
- list · method · L92-L92 — private <T> List<T> list(List<T> value)
- map · method · L93-L93 — private <K,V> Map<K,V> map(Map<K,V> value)
