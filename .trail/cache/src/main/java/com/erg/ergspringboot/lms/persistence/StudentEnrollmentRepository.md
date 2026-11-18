# src/main/java/com/erg/ergspringboot/lms/persistence/StudentEnrollmentRepository.java

- StudentEnrollmentRepository · interface · L7-L14 — public interface StudentEnrollmentRepository extends JpaRepository<StudentEnrollment, String>
- findByTenantIdAndId · method · L8-L8 — Optional<StudentEnrollment> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndIdempotencyKey · method · L9-L9 — Optional<StudentEnrollment> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);
- findByTenantIdAndStudentIdAndClassIdAndAcademicYear · method · L10-L11 — Optional<StudentEnrollment> findByTenantIdAndStudentIdAndClassIdAndAcademicYear( String tenantId, String studentId, String classId, String academicYear);
- findByTenantIdAndStudentIdAndStatusIgnoreCaseOrderByCreatedAtAsc · method · L12-L13 — List<StudentEnrollment> findByTenantIdAndStudentIdAndStatusIgnoreCaseOrderByCreatedAtAsc( String tenantId, String studentId, String status);
