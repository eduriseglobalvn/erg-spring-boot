# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/authoring/QuizDraft.java

- QuizDraft · class · L21-L63 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "quiz_drafts", indexes = { @Index(name = "idx_quiz_drafts_tenant_quiz", columnList = "tenant_id, quiz_id") } ) public class QuizDraft extends BaseEntity
