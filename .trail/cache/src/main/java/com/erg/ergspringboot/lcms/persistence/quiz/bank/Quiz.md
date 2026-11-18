# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/Quiz.java

- Quiz · class · L29-L153 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "lms_quizzes", indexes = { @Index(name = "idx_lms_quizzes_tenant_status", columnList = "tenant_id, status"), @Index(name = "idx_lms_quizzes_tenant_subject", columnList = "tenant_id, subject_id") } ) public class Quiz extends BaseEntity
