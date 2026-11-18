# src/main/java/com/erg/ergspringboot/learningstandards/persistence/LtiRegistration.java

- LtiRegistration · class · L14-L45 — @Entity @Table(name = "learning_standard_lti_registrations", indexes = { @Index(name = "idx_lti_registrations_tenant_issuer", columnList = "tenant_id, issuer, client_id", unique = true), @Index(name = "idx_lti_registrations_tenant_status", columnList = "tenant_id, status, updated_at") }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class LtiRegistration extends BaseEntity
