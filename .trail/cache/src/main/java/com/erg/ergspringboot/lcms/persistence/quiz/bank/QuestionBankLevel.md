# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/QuestionBankLevel.java

- QuestionBankLevel · class · L14-L39 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "question_bank_levels", indexes = { @Index(name = "idx_question_bank_levels_tenant_subject", columnList = "tenant_id, subject_id, order_index") } ) public class QuestionBankLevel extends BaseEntity
