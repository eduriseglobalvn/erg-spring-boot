# src/main/java/com/erg/ergspringboot/lms/persistence/Level.java

- Level · class · L20-L53 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "lms_levels", indexes = { @Index(name = "idx_lms_levels_tenant_subject", columnList = "tenant_id, subject_id"), @Index(name = "idx_lms_levels_tenant_status", columnList = "tenant_id, status") } ) public class Level extends BaseEntity
