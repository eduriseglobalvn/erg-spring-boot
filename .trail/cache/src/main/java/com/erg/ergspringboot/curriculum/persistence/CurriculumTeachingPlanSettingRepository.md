# src/main/java/com/erg/ergspringboot/curriculum/persistence/CurriculumTeachingPlanSettingRepository.java

- CurriculumTeachingPlanSettingRepository · interface · L7-L10 — public interface CurriculumTeachingPlanSettingRepository extends JpaRepository<CurriculumTeachingPlanSetting, String>
- findByTenantIdAndSchoolIdAndSubjectIdAndAcademicYear · method · L8-L9 — Optional<CurriculumTeachingPlanSetting> findByTenantIdAndSchoolIdAndSubjectIdAndAcademicYear( String tenantId, String schoolId, String subjectId, String academicYear);
