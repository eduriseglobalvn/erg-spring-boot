# src/main/java/com/erg/ergspringboot/lms/internal/readmodel/LmsStudentReadModelUseCase.java

- LmsStudentReadModelUseCase · class · L20-L123 — @Service public class LmsStudentReadModelUseCase
- LmsStudentReadModelUseCase · method · L30-L35 — public LmsStudentReadModelUseCase(LmsClassroomService classrooms, LmsAssignmentService assignments, LmsAttemptService attempts, LmsStudentService students, LmsQuizService quizzes, com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy policy)
- listAssignments · method · L37-L50 — @Cacheable( cacheNames = "lmsStudentAssignments", key = "{#access.tenantId(), #studentId, #access.scopeFingerprint(), #page, #size}", unless = "#result == null" ) public StudentAssignmentListResponse listAssignments(String studentId, UserAccessContext access, int page, int size)
- listScores · method · L52-L63 — public StudentScoreListResponse listScores(String studentId, UserAccessContext access, int page, int size)
- assignmentProgress · method · L65-L73 — public AssignmentProgressResponse assignmentProgress(String assignmentId, UserAccessContext access)
- quizStudents · method · L75-L89 — public List<AttemptResponse> quizStudents(String quizId, UserAccessContext access)
- quizStudentsPage · method · L91-L106 — public com.erg.ergspringboot.common.response.PageResponse<AttemptResponse> quizStudentsPage( String quizId, UserAccessContext access, int page, int size)
- attemptSummary · method · L109-L113 — private AttemptResponse attemptSummary(com.erg.ergspringboot.lms.persistence.projection.AttemptSummaryProjection a)
- allowed · method · L115-L115 — private boolean allowed(String classId, UserAccessContext access, Map<String, Classroom> classes)
- classrooms · method · L116-L116 — private Map<String, Classroom> classrooms(String tenant, List<Assignment> source)
- assignment · method · L117-L117 — private AssignmentResponse assignment(Assignment a)
- attempt · method · L118-L118 — private AttemptResponse attempt(Attempt a)
- tenant · method · L119-L119 — private String tenant(String value)
- value · method · L120-L120 — private double value(Double value)
- list · method · L121-L121 — private <T> List<T> list(List<T> value)
- map · method · L122-L122 — private <K,V> Map<K,V> map(Map<K,V> value)
