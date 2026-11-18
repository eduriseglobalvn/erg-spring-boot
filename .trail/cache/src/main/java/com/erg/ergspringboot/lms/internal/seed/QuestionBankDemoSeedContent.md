# src/main/java/com/erg/ergspringboot/lms/internal/seed/QuestionBankDemoSeedContent.java

- QuestionBankDemoSeedContent · class · L8-L340 — final class QuestionBankDemoSeedContent
- QuestionBankDemoSeedContent · method · L191-L192 — private QuestionBankDemoSeedContent()
- sampleEditorDraftSettings · method · L194-L213 — static Map<String, Object> sampleEditorDraftSettings()
- sampleEditorPlayerTemplate · method · L215-L217 — static Map<String, Object> sampleEditorPlayerTemplate()
- sampleEditorTree · method · L219-L243 — static List<Map<String, Object>> sampleEditorTree()
- sampleSlide · method · L245-L253 — private static Map<String, Object> sampleSlide(String id, String kind, String title)
- subject · method · L255-L257 — private static SubjectSeed subject(String id, String name, String code)
- level · method · L259-L261 — private static LevelSeed level(String id, String subjectId, String name, String code, int order)
- topics · method · L263-L265 — private static TopicSeed topics(String levelId, List<String> labels)
- question · method · L267-L283 — private static QuestionSeed question( String id, String subjectId, String levelId, String topicId, String type, String difficulty, String status, String stem, String answer, double masteryRate, int usageCount, int schoolsUsing )
- quizBankItem · method · L285-L295 — private static QuizBankItemSeed quizBankItem( String id, String title, String kind, String subjectId, String levelId, String status, List<String> questionIds )
- map · method · L297-L303 — static Map<String, Object> map(Object... entries)
- SubjectSeed · struct · L305-L306 — record SubjectSeed(String id, String name, String code)
- LevelSeed · struct · L308-L309 — record LevelSeed(String id, String subjectId, String name, String code, int order)
- TopicSeed · struct · L311-L312 — record TopicSeed(String levelId, List<String> labels)
- QuestionSeed · struct · L314-L328 — record QuestionSeed( String id, String subjectId, String levelId, String topicId, String type, String difficulty, String status, String stem, String answer, double masteryRate, int usageCount, int schoolsUsing )
- QuizBankItemSeed · struct · L330-L339 — record QuizBankItemSeed( String id, String title, String kind, String subjectId, String levelId, String status, List<String> questionIds )
