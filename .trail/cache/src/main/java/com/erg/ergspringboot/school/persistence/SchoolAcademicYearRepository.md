# src/main/java/com/erg/ergspringboot/school/persistence/SchoolAcademicYearRepository.java

- SchoolAcademicYearRepository · interface · L8-L13 — public interface SchoolAcademicYearRepository extends JpaRepository<SchoolAcademicYear, String>
- findByTenantIdAndSchoolIdOrderByStartYearDesc · method · L9-L9 — List<SchoolAcademicYear> findByTenantIdAndSchoolIdOrderByStartYearDesc(String tenantId, String schoolId);
- findByIdAndTenantIdAndSchoolId · method · L10-L10 — Optional<SchoolAcademicYear> findByIdAndTenantIdAndSchoolId(String id, String tenantId, String schoolId);
- findFirstByTenantIdAndSchoolIdAndStatus · method · L11-L11 — Optional<SchoolAcademicYear> findFirstByTenantIdAndSchoolIdAndStatus(String tenantId, String schoolId, String status);
- existsByTenantIdAndSchoolIdAndStartYear · method · L12-L12 — boolean existsByTenantIdAndSchoolIdAndStartYear(String tenantId, String schoolId, int startYear);
