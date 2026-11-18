# src/main/java/com/erg/ergspringboot/lms/internal/readmodel/LmsReadModelUseCase.java

- LmsReadModelUseCase · class · L15-L41 — @Service @Primary public class LmsReadModelUseCase implements LmsReadModelPort
- LmsReadModelUseCase · method · L23-L31 — public LmsReadModelUseCase(LmsStudentGroupReadUseCase studentGroups, LmsAssignmentProgressQueryUseCase assignmentProgress, LmsClassWorkspaceReadUseCase classWorkspace, LmsTeacherHomeworkReadUseCase teacherHomework)
- assignmentProgress · method · L33-L33 — @Override public AssignmentProgressProjection assignmentProgress(String tenantId, String assignmentId)
- studentGroups · method · L34-L34 — @Override public StudentGroupWorkspaceResponse studentGroups(String tenantId, String classId, Collection<String> allowedClassIds, String ownerUserId)
- assignmentProgressWorkspace · method · L35-L35 — @Override public AssignmentProgressWorkspaceResponse assignmentProgressWorkspace(String tenantId, String assignmentId, String attemptStatus, Integer page, Integer size)
- schoolClassWorkspaces · method · L36-L36 — @Override public Page<ClassWorkspaceProjection> schoolClassWorkspaces(String tenantId, String schoolId, String status, Pageable pageable)
- classWorkspace · method · L37-L37 — @Override public ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize)
- classWorkspace · method · L38-L38 — @Override public ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize, boolean includeScoreSummary)
- classWorkspace · method · L39-L39 — @Override public ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize, boolean includeScoreSummary, boolean includeRiskSummary)
- teacherHomeworkWorkspace · method · L40-L40 — @Override public TeacherHomeworkWorkspaceResponse teacherHomeworkWorkspace(String tenantId, String teacherId, String status, Integer page, Integer size)
