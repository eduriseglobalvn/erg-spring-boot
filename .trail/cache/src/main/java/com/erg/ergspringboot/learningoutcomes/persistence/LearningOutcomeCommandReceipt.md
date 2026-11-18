# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningOutcomeCommandReceipt.java

- LearningOutcomeCommandReceipt · class · L13-L39 — @Entity @Table(name = "learning_outcome_command_receipts", indexes = { @Index(name = "idx_learning_outcome_receipts_tenant_key", columnList = "tenant_id, idempotency_key, operation", unique = true) }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class LearningOutcomeCommandReceipt extends BaseEntity
