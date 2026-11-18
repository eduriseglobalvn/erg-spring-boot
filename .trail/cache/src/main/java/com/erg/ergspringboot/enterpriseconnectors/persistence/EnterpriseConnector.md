# src/main/java/com/erg/ergspringboot/enterpriseconnectors/persistence/EnterpriseConnector.java

- EnterpriseConnector · class · L14-L51 — @Entity @Table(name = "enterprise_connectors", indexes = { @Index(name = "idx_enterprise_connectors_tenant_status", columnList = "tenant_id, status, updated_at"), @Index(name = "ux_enterprise_connectors_provider", columnList = "tenant_id, provider_key", unique = true) }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class EnterpriseConnector extends BaseEntity
