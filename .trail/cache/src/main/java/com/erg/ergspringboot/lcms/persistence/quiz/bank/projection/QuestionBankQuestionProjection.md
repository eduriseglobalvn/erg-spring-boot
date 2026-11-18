# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/projection/QuestionBankQuestionProjection.java

- QuestionBankQuestionProjection · struct · L8-L30 — public record QuestionBankQuestionProjection( String id, ContentScope scope, String subjectId, String subjectLabel, String levelId, String levelLabel, String topicId, String topicLabel, String title, String objective, String type, String difficulty, String status, List<String> tags, List<QuestionChoice> choices, Object answer, Double masteryRate, Integer usageCount, Integer schoolsUsing, OffsetDateTime updatedAt )
