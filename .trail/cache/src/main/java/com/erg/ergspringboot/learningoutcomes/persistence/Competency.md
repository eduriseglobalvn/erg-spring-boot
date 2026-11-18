# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/Competency.java

- Competency · class · L14-L51 — @Entity @Table(name = "competencies", indexes = { @Index(name = "idx_competencies_tenant_status", columnList = "tenant_id, status, updated_at"), @Index(name = "idx_competencies_tenant_scope", columnList = "tenant_id, education_unit_id") }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class Competency extends BaseEntity
