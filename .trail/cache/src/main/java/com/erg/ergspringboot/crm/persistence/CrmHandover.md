# src/main/java/com/erg/ergspringboot/crm/persistence/CrmHandover.java

- CrmHandover · class · L17-L55 — @Entity @Table(name = "crm_handovers", indexes = { @Index(name = "idx_crm_handovers_tenant_school", columnList = "tenant_id, school_id"), @Index(name = "idx_crm_handovers_opportunity", columnList = "opportunity_id") }) @Data @NoArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CrmHandover extends BaseEntity
