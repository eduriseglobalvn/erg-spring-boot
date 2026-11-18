# src/main/java/com/erg/ergspringboot/learningstandards/persistence/LearningPackage.java

- LearningPackage · class · L14-L55 — @Entity @Table(name = "learning_standard_packages", indexes = { @Index(name = "idx_learning_standard_packages_tenant_status", columnList = "tenant_id, status, updated_at"), @Index(name = "idx_learning_standard_packages_tenant_artifact", columnList = "tenant_id, artifact_key", unique = true) }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class LearningPackage extends BaseEntity
