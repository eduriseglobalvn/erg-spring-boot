# src/main/java/com/erg/ergspringboot/lms/persistence/AssignmentRecipient.java

- AssignmentRecipient · class · L18-L49 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "assignment_recipients", indexes = { @Index(name = "idx_assignment_recipients_tenant_student", columnList = "tenant_id, student_id"), @Index(name = "idx_assignment_recipients_tenant_class", columnList = "tenant_id, class_id") } ) public class AssignmentRecipient extends BaseEntity
