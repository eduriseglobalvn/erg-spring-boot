# src/main/java/com/erg/ergspringboot/lms/internal/readmodel/LmsStudentGroupReadUseCase.java

- LmsStudentGroupReadUseCase · class · L14-L51 — @Service public class LmsStudentGroupReadUseCase
- LmsStudentGroupReadUseCase · method · L19-L21 — public LmsStudentGroupReadUseCase(StudentGroupRepository groups, StudentGroupMemberRepository members)
- query · method · L23-L44 — @Cacheable(cacheNames = "lmsStudentGroups", key = "{#tenantId, #classId, #allowedClassIds, #ownerUserId}", unless = "#result == null") public StudentGroupWorkspaceResponse query(String tenantId, String classId, Collection<String> allowedClassIds, String ownerUserId)
- response · method · L46-L46 — private StudentGroupResponse response(StudentGroup group, List<String> ids)
- matches · method · L47-L47 — private boolean matches(StudentGroup group, String requestedClass, Set<String> allowed, String owner)
- normalize · method · L48-L48 — private Set<String> normalize(Collection<String> ids)
- requireText · method · L49-L49 — private String requireText(String value, String field)
- blank · method · L50-L50 — private String blank(String value)
