package com.erg.ergspringboot.lms.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StudentEnrollmentRepository extends JpaRepository<StudentEnrollment, String> {
    Optional<StudentEnrollment> findByTenantIdAndId(String tenantId, String id);
    Optional<StudentEnrollment> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);
    Optional<StudentEnrollment> findByTenantIdAndStudentIdAndClassIdAndAcademicYear(
            String tenantId, String studentId, String classId, String academicYear);
    List<StudentEnrollment> findByTenantIdAndStudentIdAndStatusIgnoreCaseOrderByCreatedAtAsc(
            String tenantId, String studentId, String status);

    /** The classes the student is in now, primary and enrolled; empty when the id is no student of the tenant. */
    @Query(nativeQuery = true, value = """
            select s.academic_class_id from lms_students s
            where s.tenant_id = :tenantId and s.id = :studentId and s.academic_class_id is not null
            union
            select e.class_id from lms_student_enrollments e
            where e.tenant_id = :tenantId and e.student_id = :studentId and upper(e.status) = 'ENROLLED' and e.class_id is not null
            """)
    List<String> findCurrentClassIds(String tenantId, String studentId);

    /** Closes the student's open enrolments in every other class; true when they already have an open one in {@code classId}. */
    default boolean leaveOtherClasses(String tenantId, String studentId, String classId) {
        boolean enrolled = false;
        for (StudentEnrollment row : findByTenantIdAndStudentIdAndStatusIgnoreCaseOrderByCreatedAtAsc(tenantId, studentId, "ENROLLED")) {
            if (classId.equals(row.getClassId())) { enrolled = true; continue; }
            row.setStatus("TRANSFERRED");
            save(row);
        }
        return enrolled;
    }
}
