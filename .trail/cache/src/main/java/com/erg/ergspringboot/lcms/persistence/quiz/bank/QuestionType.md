# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/QuestionType.java

- QuestionType · class · L13-L46 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "question_types", indexes = { @Index(name = "idx_question_types_runtime_kind", columnList = "runtime_kind") } ) public class QuestionType extends BaseEntity
