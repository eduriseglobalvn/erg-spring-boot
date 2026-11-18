# src/main/java/com/erg/ergspringboot/lms/persistence/Subject.java

- Subject · class · L20-L50 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "lms_subjects", indexes = { @Index(name = "idx_lms_subjects_tenant_status", columnList = "tenant_id, status"), @Index(name = "idx_lms_subjects_tenant_code", columnList = "tenant_id, code") } ) public class Subject extends BaseEntity
