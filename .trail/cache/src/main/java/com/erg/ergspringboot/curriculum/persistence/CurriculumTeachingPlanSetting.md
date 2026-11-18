# src/main/java/com/erg/ergspringboot/curriculum/persistence/CurriculumTeachingPlanSetting.java

- CurriculumTeachingPlanSetting · class · L13-L46 — @Entity @Table(name = "curriculum_teaching_plan_settings", indexes = { @Index(name = "idx_curriculum_teaching_plan_scope", columnList = "tenant_id, school_id, subject_id, academic_year") }) @Data @NoArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CurriculumTeachingPlanSetting extends BaseEntity
