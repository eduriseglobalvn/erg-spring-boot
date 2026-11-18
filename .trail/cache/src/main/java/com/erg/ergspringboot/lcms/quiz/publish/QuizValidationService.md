# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuizValidationService.java

- QuizValidationService · class · L18-L53 — @Service public class QuizValidationService
- ValidationError · struct · L21-L22 — public record ValidationError(String path, String code, String message)
- validate · method · L24-L39 — public List<ValidationError> validate(CompiledQuiz compiled)
- validateAnswerKey · method · L41-L47 — private void validateAnswerKey(CompiledQuestion question, String path, List<ValidationError> errors)
- missing · method · L49-L52 — private ValidationError missing(String path, String what)
