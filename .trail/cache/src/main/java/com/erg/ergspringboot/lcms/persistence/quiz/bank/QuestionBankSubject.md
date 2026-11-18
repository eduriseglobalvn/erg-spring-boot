# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/QuestionBankSubject.java

- QuestionBankSubject · class · L14-L36 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "question_bank_subjects", indexes = { @Index(name = "idx_question_bank_subjects_tenant", columnList = "tenant_id, label") } ) public class QuestionBankSubject extends BaseEntity
