# src/main/java/com/erg/ergspringboot/lms/LmsReadModelPort.java

- LmsReadModelPort · interface · L12-L26 — public interface LmsReadModelPort
- assignmentProgress · method · L13-L13 — AssignmentProgressProjection assignmentProgress(String tenantId, String assignmentId);
- studentGroups · method · L14-L14 — StudentGroupWorkspaceResponse studentGroups(String tenantId, String classId, Collection<String> allowedClassIds, String ownerUserId);
- assignmentProgressWorkspace · method · L15-L15 — AssignmentProgressWorkspaceResponse assignmentProgressWorkspace(String tenantId, String assignmentId, String attemptStatus, Integer page, Integer size);
- schoolClassWorkspaces · method · L16-L16 — Page<ClassWorkspaceProjection> schoolClassWorkspaces(String tenantId, String schoolId, String status, Pageable pageable);
- classWorkspace · method · L17-L18 — ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize);
- classWorkspace · method · L19-L21 — ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize, boolean includeScoreSummary);
- classWorkspace · method · L22-L24 — ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize, boolean includeScoreSummary, boolean includeRiskSummary);
- teacherHomeworkWorkspace · method · L25-L25 — TeacherHomeworkWorkspaceResponse teacherHomeworkWorkspace(String tenantId, String teacherId, String status, Integer page, Integer size);
