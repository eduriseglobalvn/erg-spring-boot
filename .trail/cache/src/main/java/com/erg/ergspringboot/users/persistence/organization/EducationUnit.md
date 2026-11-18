# src/main/java/com/erg/ergspringboot/users/persistence/organization/EducationUnit.java

- EducationUnit · class · L26-L86 — @Entity @Table( name = "education_units", indexes = { @Index(name = "idx_education_units_parent", columnList = "parent_id"), @Index(name = "idx_education_units_type_status", columnList = "type, status"), @Index(name = "idx_education_units_name", columnList = "name") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class EducationUnit extends BaseEntity
