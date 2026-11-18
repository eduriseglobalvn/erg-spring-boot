# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningPathNode.java

- LearningPathNode · class · L13-L39 — @Entity @Table(name = "learning_path_nodes", indexes = { @Index(name = "idx_learning_path_nodes_tenant_path", columnList = "tenant_id, path_id, sort_order") }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class LearningPathNode extends BaseEntity
