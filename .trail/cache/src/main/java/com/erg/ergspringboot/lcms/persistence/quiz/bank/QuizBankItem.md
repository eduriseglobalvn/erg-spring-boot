# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/QuizBankItem.java

- QuizBankItem · class · L20-L60 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "quiz_bank_items", indexes = { @Index(name = "idx_quiz_bank_items_tenant_subject_level", columnList = "tenant_id, subject_id, level_id") } ) public class QuizBankItem extends BaseEntity
