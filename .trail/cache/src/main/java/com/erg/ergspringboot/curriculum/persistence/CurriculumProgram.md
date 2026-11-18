# src/main/java/com/erg/ergspringboot/curriculum/persistence/CurriculumProgram.java

- CurriculumProgram · class · L13-L30 — @Entity @Table(name = "curriculum_programs", indexes = { @Index(name = "idx_curriculum_program_scope", columnList = "tenant_id, subject_id, level_id, academic_year, status") }) @Data @NoArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CurriculumProgram extends BaseEntity
