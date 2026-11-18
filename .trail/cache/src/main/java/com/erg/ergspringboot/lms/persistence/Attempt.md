# src/main/java/com/erg/ergspringboot/lms/persistence/Attempt.java

- Attempt · class · L20-L139 — @Data @NoArgsConstructor @AllArgsConstructor @Entity @Table( name = "lms_attempts", indexes = { @Index(name = "idx_lms_attempts_tenant_student", columnList = "tenant_id, student_id"), @Index(name = "idx_lms_attempts_tenant_assignment", columnList = "tenant_id, assignment_id"), @Index(name = "idx_lms_attempts_tenant_quiz", columnList = "tenant_id, quiz_id"), @Index(name = "idx_lms_attempts_status", columnList = "tenant_id, status") } ) public class Attempt
