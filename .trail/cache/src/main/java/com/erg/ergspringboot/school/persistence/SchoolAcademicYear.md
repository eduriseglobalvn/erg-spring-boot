# src/main/java/com/erg/ergspringboot/school/persistence/SchoolAcademicYear.java

- SchoolAcademicYear · class · L14-L42 — @Entity @Table(name = "school_academic_years", indexes = { @Index(name = "idx_school_year_tenant_school_status", columnList = "tenant_id, school_id, status, start_year") }) @Data @NoArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class SchoolAcademicYear extends BaseEntity
