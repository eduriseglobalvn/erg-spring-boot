# src/main/java/com/erg/ergspringboot/lms/persistence/Classroom.java

- Classroom · class · L14-L50 — @Entity @Table( name = "academic_classes", indexes = { @Index(name = "idx_academic_classes_tenant_school", columnList = "tenant_id, school_id"), @Index(name = "idx_academic_classes_tenant_teacher", columnList = "tenant_id, homeroom_teacher_id"), @Index(name = "idx_academic_classes_tenant_status", columnList = "tenant_id, status") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class Classroom extends BaseEntity
