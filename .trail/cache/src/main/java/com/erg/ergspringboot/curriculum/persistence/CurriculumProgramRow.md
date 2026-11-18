# src/main/java/com/erg/ergspringboot/curriculum/persistence/CurriculumProgramRow.java

- CurriculumProgramRow · class · L13-L30 — @Entity @Table(name = "curriculum_program_rows", indexes = { @Index(name = "idx_curriculum_program_rows_order", columnList = "tenant_id, program_id, sort_order, period") }) @Data @NoArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CurriculumProgramRow extends BaseEntity
