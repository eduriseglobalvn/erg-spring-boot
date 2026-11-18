# src/main/java/com/erg/ergspringboot/lms/persistence/AssignmentResource.java

- AssignmentResource · class · L19-L54 — @Data @NoArgsConstructor @AllArgsConstructor @Entity @IdClass(AssignmentResourceId.class) @Table( name = "assignment_resources", indexes = { @Index(name = "idx_assignment_resources_tenant_quiz", columnList = "tenant_id, quiz_id") } ) public class AssignmentResource
