# src/main/java/com/erg/ergspringboot/lms/internal/readmodel/JpaLmsAssignmentQueryAdapter.java

- JpaLmsAssignmentQueryAdapter · class · L17-L30 — @Service public class JpaLmsAssignmentQueryAdapter implements LmsAssignmentQueryPort
- JpaLmsAssignmentQueryAdapter · method · L21-L23 — public JpaLmsAssignmentQueryAdapter(AssignmentRepository assignments)
- findAssignmentDetail · method · L25-L25 — @Override public Optional<AssignmentDetailProjection> findAssignmentDetail(String tenantId, String assignmentId)
- findAssignmentRecipients · method · L26-L26 — @Override public Page<RecipientProgressProjection> findAssignmentRecipients(String tenantId, String assignmentId, Pageable pageable)
- findAssignmentMissingLateStudents · method · L27-L27 — @Override public Page<MissingLateStudentProjection> findAssignmentMissingLateStudents(String tenantId, String assignmentId, Pageable pageable)
- findTeacherAssignmentCards · method · L28-L28 — @Override public Page<AssignmentCardProjection> findTeacherAssignmentCards(String tenantId, String teacherId, String status, Pageable pageable)
- summarizeTeacherHomeworkWorkspace · method · L29-L29 — @Override public TeacherHomeworkSummaryProjection summarizeTeacherHomeworkWorkspace(String tenantId, String teacherId)
