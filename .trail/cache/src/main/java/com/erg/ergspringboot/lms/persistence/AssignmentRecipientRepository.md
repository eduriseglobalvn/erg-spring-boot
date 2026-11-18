# src/main/java/com/erg/ergspringboot/lms/persistence/AssignmentRecipientRepository.java

- AssignmentRecipientRepository · interface · L7-L22 — public interface AssignmentRecipientRepository extends JpaRepository<AssignmentRecipient, String>
- findByAssignmentId · method · L9-L9 — List<AssignmentRecipient> findByAssignmentId(String assignmentId);
- findByTenantIdAndStudentId · method · L11-L11 — List<AssignmentRecipient> findByTenantIdAndStudentId(String tenantId, String studentId);
- findByAssignmentIdAndStudentId · method · L13-L13 — Optional<AssignmentRecipient> findByAssignmentIdAndStudentId(String assignmentId, String studentId);
- findFirstByTenantIdAndAssignmentIdAndStudentId · method · L15-L15 — Optional<AssignmentRecipient> findFirstByTenantIdAndAssignmentIdAndStudentId(String tenantId, String assignmentId, String studentId);
- countByAssignmentId · method · L17-L17 — long countByAssignmentId(String assignmentId);
- deleteByAssignmentId · method · L19-L19 — void deleteByAssignmentId(String assignmentId);
- deleteByAssignmentIdAndStudentId · method · L21-L21 — void deleteByAssignmentIdAndStudentId(String assignmentId, String studentId);
