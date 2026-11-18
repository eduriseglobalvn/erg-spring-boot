# src/test/java/com/erg/ergspringboot/lcms/quiz/publish/QuizValidationServiceTest.java

- QuizValidationServiceTest · class · L14-L74 — class QuizValidationServiceTest
- validate · method · L19-L23 — private List<ValidationError> validate(Map<String, Object>... slides)
- passesWhenAutoGradableQuestionHasAnswerKey · method · L25-L35 — @Test void passesWhenAutoGradableQuestionHasAnswerKey()
- failsWhenNoAutoGradableQuestion · method · L37-L41 — @Test void failsWhenNoAutoGradableQuestion()
- failsWhenSingleChoiceHasNoCorrectOption · method · L43-L53 — @Test void failsWhenSingleChoiceHasNoCorrectOption()
- allowsEssayWithoutPerQuestionPoints · method · L55-L63 — @Test void allowsEssayWithoutPerQuestionPoints()
- allowsLikertSurveyWithoutAnswerKey · method · L65-L73 — @Test void allowsLikertSurveyWithoutAnswerKey()
