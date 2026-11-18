# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/QuestionBankCategory.java

- QuestionBankCategory · class · L14-L37 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "question_bank_categories", indexes = { @Index(name = "idx_question_bank_categories_tenant_scope", columnList = "tenant_id, subject_id, level_id") } ) public class QuestionBankCategory extends BaseEntity
