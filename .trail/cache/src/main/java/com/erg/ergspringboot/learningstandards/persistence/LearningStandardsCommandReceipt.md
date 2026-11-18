# src/main/java/com/erg/ergspringboot/learningstandards/persistence/LearningStandardsCommandReceipt.java

- LearningStandardsCommandReceipt · class · L13-L34 — @Entity @Table(name = "learning_standard_command_receipts", indexes = { @Index(name = "idx_learning_standard_receipts_tenant_key", columnList = "tenant_id, idempotency_key, operation", unique = true) }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class LearningStandardsCommandReceipt extends BaseEntity
