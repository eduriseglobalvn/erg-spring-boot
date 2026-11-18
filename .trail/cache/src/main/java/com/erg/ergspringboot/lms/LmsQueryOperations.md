# src/main/java/com/erg/ergspringboot/lms/LmsQueryOperations.java

- LmsQueryOperations · class · L11-L40 — @Service public class LmsQueryOperations
- LmsQueryOperations · method · L15-L17 — public LmsQueryOperations(LmsReadModelPort reads)
- classWorkspace · method · L19-L24 — public ClassWorkspaceResponse classWorkspace(String tenantId, String classId, String schoolId, String studentStatus, Integer page, Integer size, String assignmentStatus, Integer assignmentPage, Integer assignmentSize, boolean includeScoreSummary, boolean includeRiskSummary)
- teacherHomeworkWorkspace · method · L26-L29 — public TeacherHomeworkWorkspaceResponse teacherHomeworkWorkspace(String tenantId, String teacherId, String status, Integer page, Integer size)
- assignmentProgressWorkspace · method · L31-L34 — public AssignmentProgressWorkspaceResponse assignmentProgressWorkspace(String tenantId, String assignmentId, String attemptStatus, Integer page, Integer size)
- studentGroups · method · L36-L39 — public StudentGroupWorkspaceResponse studentGroups(String tenantId, String classId, List<String> readableClassIds, String userId)
