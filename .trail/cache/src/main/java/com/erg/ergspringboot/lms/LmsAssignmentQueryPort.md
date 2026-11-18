# src/main/java/com/erg/ergspringboot/lms/LmsAssignmentQueryPort.java

- LmsAssignmentQueryPort · interface · L14-L20 — public interface LmsAssignmentQueryPort
- findAssignmentDetail · method · L15-L15 — Optional<AssignmentDetailProjection> findAssignmentDetail(String tenantId, String assignmentId);
- findAssignmentRecipients · method · L16-L16 — Page<RecipientProgressProjection> findAssignmentRecipients(String tenantId, String assignmentId, Pageable pageable);
- findAssignmentMissingLateStudents · method · L17-L17 — Page<MissingLateStudentProjection> findAssignmentMissingLateStudents(String tenantId, String assignmentId, Pageable pageable);
- findTeacherAssignmentCards · method · L18-L18 — Page<AssignmentCardProjection> findTeacherAssignmentCards(String tenantId, String teacherId, String status, Pageable pageable);
- summarizeTeacherHomeworkWorkspace · method · L19-L19 — TeacherHomeworkSummaryProjection summarizeTeacherHomeworkWorkspace(String tenantId, String teacherId);
