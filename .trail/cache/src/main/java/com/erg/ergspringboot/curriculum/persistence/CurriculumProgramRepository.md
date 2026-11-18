# src/main/java/com/erg/ergspringboot/curriculum/persistence/CurriculumProgramRepository.java

- CurriculumProgramRepository · interface · L7-L10 — public interface CurriculumProgramRepository extends JpaRepository<CurriculumProgram, String>
- findByTenantIdAndSubjectIdAndLevelIdAndAcademicYear · method · L8-L9 — Optional<CurriculumProgram> findByTenantIdAndSubjectIdAndLevelIdAndAcademicYear( String tenantId, String subjectId, String levelId, String academicYear);
