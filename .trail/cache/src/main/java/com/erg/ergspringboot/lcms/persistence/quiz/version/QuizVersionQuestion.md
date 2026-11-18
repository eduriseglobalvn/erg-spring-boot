# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/version/QuizVersionQuestion.java

- QuizVersionQuestion · class · L22-L79 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "quiz_version_questions", indexes = { @Index(name = "idx_qvq_version_order", columnList = "quiz_version_id, order_index"), @Index(name = "idx_qvq_kind", columnList = "kind") } ) public class QuizVersionQuestion extends BaseEntity
