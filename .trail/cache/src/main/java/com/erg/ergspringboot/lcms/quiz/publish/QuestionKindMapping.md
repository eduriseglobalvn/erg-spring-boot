# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuestionKindMapping.java

- QuestionKindMapping · class · L13-L51 — public final class QuestionKindMapping
- Mapping · struct · L24-L25 — public record Mapping(String runtimeKind, String gradingPolicy, boolean autoGradable)
- QuestionKindMapping · method · L27-L28 — private QuestionKindMapping()
- isQuestionType · method · L30-L35 — public static boolean isQuestionType(String authoringType)
- forAuthoringType · method · L38-L42 — public static Mapping forAuthoringType(String authoringType)
- requireRuntimeKind · method · L44-L46 — public static QuestionKindDescriptor requireRuntimeKind(String runtimeKind)
- normalize · method · L48-L50 — private static String normalize(String value)
