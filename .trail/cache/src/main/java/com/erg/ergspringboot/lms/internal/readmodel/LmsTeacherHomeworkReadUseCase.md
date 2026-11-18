# src/main/java/com/erg/ergspringboot/lms/internal/readmodel/LmsTeacherHomeworkReadUseCase.java

- LmsTeacherHomeworkReadUseCase · class · L23-L50 — @Service public class LmsTeacherHomeworkReadUseCase
- LmsTeacherHomeworkReadUseCase · method · L27-L29 — @Autowired public LmsTeacherHomeworkReadUseCase(LmsAssignmentQueryPort assignments, AssignmentResourceRepository resources, ClassroomRepository classrooms, LmsAttemptQueryPort attempts, StudentRepository students)
- query · method · L30-L39 — @Cacheable(cacheNames="lmsHomeworkWorkspace",key="{#tenantId, #teacherId, #status, #page, #size}",unless="#result == null") public TeacherHomeworkWorkspaceResponse query(String tenantId,String teacherId,String status,Integer page,Integer size)
- summary · method · L40-L40 — private TeacherHomeworkSummaryResponse summary(TeacherHomeworkSummaryProjection p)
- options · method · L41-L41 — private List<ClassOptionResponse> options(List<ClassOptionProjection> ps)
- cardPage · method · L42-L42 — private PageResponse<HomeworkAssignmentCardResponse> cardPage(Page<AssignmentCardProjection> p,String tenant)
- resourceDtos · method · L43-L43 — private List<AssignmentResourceResponse> resourceDtos(List<AssignmentResourceProjection> rs)
- resourceMap · method · L44-L44 — private Map<String,List<AssignmentResourceProjection>> resourceMap(String tenant,List<AssignmentCardProjection> cards)
- pendingPage · method · L45-L45 — private PageResponse<PendingReviewResponse> pendingPage(Page<PendingReviewProjection> p)
- overduePage · method · L46-L46 — private PageResponse<OverdueStudentResponse> overduePage(Page<OverdueStudentProjection> p)
- page · method · L47-L47 — private <T> PageResponse<T> page(List<T> items,Page<?> p)
- bound · method · L48-L48 — private int bound(Long v)
- percent · method · L48-L48 — private int percent(Double v)
- require · method · L49-L49 — private String require(String v,String f)
