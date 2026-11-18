# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/version/QuizVersionSection.java

- QuizVersionSection · class · L14-L37 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "quiz_version_sections", indexes = { @Index(name = "idx_quiz_version_sections_version", columnList = "quiz_version_id, order_index") } ) public class QuizVersionSection extends BaseEntity
