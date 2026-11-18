# src/main/java/com/erg/ergspringboot/learningstandards/persistence/XapiStatement.java

- XapiStatement · class · L15-L48 — @Entity @Table(name = "learning_standard_xapi_statements", indexes = { @Index(name = "idx_xapi_statements_tenant_statement", columnList = "tenant_id, statement_id", unique = true), @Index(name = "idx_xapi_statements_tenant_received", columnList = "tenant_id, received_at") }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class XapiStatement extends BaseEntity
