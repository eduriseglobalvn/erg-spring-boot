# src/main/java/com/erg/ergspringboot/school/persistence/SchoolGradeRepository.java

- SchoolGradeRepository · interface · L8-L14 — public interface SchoolGradeRepository extends JpaRepository<SchoolGrade, String>
- findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc · method · L9-L10 — List<SchoolGrade> findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc( String tenantId, String schoolId, String academicYearId);
- findByTenantIdAndSchoolIdAndAcademicYearIdAndGradeCode · method · L11-L12 — Optional<SchoolGrade> findByTenantIdAndSchoolIdAndAcademicYearIdAndGradeCode( String tenantId, String schoolId, String academicYearId, String gradeCode);
- countByTenantIdAndSchoolIdAndAcademicYearId · method · L13-L13 — long countByTenantIdAndSchoolIdAndAcademicYearId(String tenantId, String schoolId, String academicYearId);
