# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningPath.java

- LearningPath · class · L14-L51 — @Entity @Table(name = "learning_paths", indexes = { @Index(name = "idx_learning_paths_tenant_status", columnList = "tenant_id, status, updated_at"), @Index(name = "idx_learning_paths_tenant_scope", columnList = "tenant_id, education_unit_id, class_id") }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class LearningPath extends BaseEntity
