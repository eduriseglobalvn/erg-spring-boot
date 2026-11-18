# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/bank/Question.java

- Question · class · L29-L149 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "lms_questions", indexes = { @Index(name = "idx_lms_questions_tenant_status", columnList = "tenant_id, status"), @Index(name = "idx_lms_questions_tenant_subject", columnList = "tenant_id, subject_id"), @Index(name = "idx_lms_questions_tenant_topic", columnList = "tenant_id, topic_id") } ) public class Question extends BaseEntity
