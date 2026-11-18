# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuestionKindRegistry.java

- QuestionKindRegistry · class · L15-L95 — public final class QuestionKindRegistry
- QuestionKindRegistry · method · L68-L68 — private QuestionKindRegistry()
- all · method · L70-L72 — public static List<QuestionKindDescriptor> all()
- byRuntimeKind · method · L74-L76 — public static Optional<QuestionKindDescriptor> byRuntimeKind(String runtimeKind)
- byAuthoringType · method · L78-L80 — public static Optional<QuestionKindDescriptor> byAuthoringType(String authoringType)
- requireRuntimeKind · method · L82-L85 — public static QuestionKindDescriptor requireRuntimeKind(String runtimeKind)
- descriptor · method · L87-L90 — private static QuestionKindDescriptor descriptor(String runtimeKind, Set<String> aliases, String policy, boolean autoGradable, QuestionKindStrategy strategy)
- normalize · method · L92-L94 — private static String normalize(String value)
