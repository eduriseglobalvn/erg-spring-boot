# src/main/java/com/erg/ergspringboot/enterpriseconnectors/persistence/EnterpriseConnectorCommandReceipt.java

- EnterpriseConnectorCommandReceipt · class · L13-L34 — @Entity @Table(name = "enterprise_connector_command_receipts", indexes = { @Index(name = "ux_enterprise_connector_receipts_key", columnList = "tenant_id, operation, idempotency_key", unique = true) }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class EnterpriseConnectorCommandReceipt extends BaseEntity
