# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/CompiledQuiz.java

- CompiledQuiz · struct · L11-L40 — public record CompiledQuiz( List<CompiledSection> sections, List<CompiledQuestion> questions, Map<String, Object> runtimeQuiz, Map<String, Object> answerKey )
- CompiledSection · struct · L18-L23 — public record CompiledSection( String sectionId, String title, int orderIndex )
- CompiledQuestion · struct · L25-L39 — public record CompiledQuestion( String runtimeQuestionId, String sourceSlideId, String sectionId, String bankQuestionId, String kind, String authoringType, java.math.BigDecimal points, boolean autoGradable, String gradingPolicy, int orderIndex, Map<String, Object> body, Map<String, Object> answerKey )
