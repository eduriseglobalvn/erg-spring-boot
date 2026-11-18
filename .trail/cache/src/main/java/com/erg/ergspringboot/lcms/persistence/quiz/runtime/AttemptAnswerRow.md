# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/runtime/AttemptAnswerRow.java

- AttemptAnswerRow · class · L23-L74 — @Data @NoArgsConstructor @AllArgsConstructor @Entity @IdClass(AttemptAnswerId.class) @Table( name = "attempt_answers", indexes = { @Index(name = "idx_attempt_answers_question", columnList = "quiz_version_question_id"), @Index(name = "idx_attempt_answers_attempt", columnList = "attempt_id") } ) public class AttemptAnswerRow
