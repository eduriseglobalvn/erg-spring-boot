# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuizCompileService.java

- QuizCompileService · class · L30-L209 — @Service public class QuizCompileService
- compile · method · L37-L40 — @SuppressWarnings("unchecked") public CompiledQuiz compile(Map<String, Object> settings, Object tree)
- compile · method · L42-L103 — @SuppressWarnings("unchecked") public CompiledQuiz compile( Map<String, Object> settings, Object tree, Map<String, Map<String, Object>> questionSettings, Map<String, Map<String, Object>> questionSetSettings )
- buildRuntimeQuiz · method · L105-L150 — private Map<String, Object> buildRuntimeQuiz( Map<String, Object> settings, List<CompiledSection> sections, List<CompiledQuestion> questions )
- firstNonNull · method · L152-L159 — private Object firstNonNull(Object... values)
- countQuestionSlides · method · L161-L172 — private int countQuestionSlides(List<Map<String, Object>> groups)
- autoQuestionPoints · method · L174-L182 — private BigDecimal autoQuestionPoints(int questionIndex, int totalQuestionCount)
- asMapList · method · L184-L195 — @SuppressWarnings("unchecked") private List<Map<String, Object>> asMapList(Object value)
- string · method · L197-L199 — private String string(Object value)
- firstNonBlank · method · L201-L208 — private String firstNonBlank(String... values)
