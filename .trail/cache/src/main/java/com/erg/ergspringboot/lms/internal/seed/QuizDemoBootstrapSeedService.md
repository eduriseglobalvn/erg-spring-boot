# src/main/java/com/erg/ergspringboot/lms/internal/seed/QuizDemoBootstrapSeedService.java

- QuizDemoBootstrapSeedService · class · L13-L125 — @Service public class QuizDemoBootstrapSeedService
- QuizDemoBootstrapSeedService · method · L24-L32 — public QuizDemoBootstrapSeedService( QuizRepository quizRepository, QuizDraftRepository quizDraftRepository, QuizPublishService quizPublishService )
- seedQuizDemos · method · L34-L60 — @Transactional("postgresTransactionManager") public void seedQuizDemos()
- seedDemo · method · L62-L124 — private void seedDemo( String quizId, String title, String subtitle, String kind, String mode, boolean shuffleQuestions, boolean shuffleChoices, boolean revealFeedbackPerStep, String gradingMode, String versionLabel )
