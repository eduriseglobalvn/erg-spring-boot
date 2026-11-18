# src/main/java/com/erg/ergspringboot/lms/persistence/StudentGroup.java

- StudentGroup · class · L17-L49 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "student_groups", indexes = { @Index(name = "idx_student_groups_tenant", columnList = "tenant_id, class_id") } ) public class StudentGroup extends BaseEntity
