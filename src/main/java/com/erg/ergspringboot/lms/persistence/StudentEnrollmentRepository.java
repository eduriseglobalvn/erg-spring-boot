package com.erg.ergspringboot.lms.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentEnrollmentRepository extends JpaRepository<StudentEnrollment, String> {
    Optional<StudentEnrollment> findByTenantIdAndId(String tenantId, String id);
    Optional<StudentEnrollment> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);
    Optional<StudentEnrollment> findByTenantIdAndStudentIdAndClassIdAndAcademicYear(
            String tenantId, String studentId, String classId, String academicYear);
    List<StudentEnrollment> findByTenantIdAndStudentIdAndStatusIgnoreCaseOrderByCreatedAtAsc(
            String tenantId, String studentId, String status);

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
