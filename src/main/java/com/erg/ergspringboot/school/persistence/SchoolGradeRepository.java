package com.erg.ergspringboot.school.persistence;

import com.erg.ergspringboot.school.persistence.SchoolGrade;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SchoolGradeRepository extends JpaRepository<SchoolGrade, String> {
    List<SchoolGrade> findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc(
            String tenantId, String schoolId, String academicYearId);
    Optional<SchoolGrade> findByTenantIdAndSchoolIdAndAcademicYearIdAndGradeCode(
            String tenantId, String schoolId, String academicYearId, String gradeCode);
    /** [school id, grade code] of each school's current school year, in the school's own order. */
    @Query("""
            select grade.schoolId, grade.gradeCode from SchoolGrade grade
            join SchoolOperationalProfile profile on profile.schoolId = grade.schoolId and profile.tenantId = grade.tenantId
                and profile.currentAcademicYearId = grade.academicYearId
            where grade.tenantId = :tenantId and grade.schoolId in :schoolIds
            order by grade.sortOrder
            """)
    List<Object[]> currentGradeCodes(String tenantId, Collection<String> schoolIds);

    long countByTenantIdAndSchoolIdAndAcademicYearId(String tenantId, String schoolId, String academicYearId);
}
