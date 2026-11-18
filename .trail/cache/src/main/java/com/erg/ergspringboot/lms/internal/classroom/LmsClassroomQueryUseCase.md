# src/main/java/com/erg/ergspringboot/lms/internal/classroom/LmsClassroomQueryUseCase.java

- LmsClassroomQueryUseCase · class · L14-L46 — @Service public class LmsClassroomQueryUseCase
- LmsClassroomQueryUseCase · method · L18-L18 — public LmsClassroomQueryUseCase(LmsClassroomService classrooms)
- listEducationUnits · method · L20-L29 — public EducationUnitListResponse listEducationUnits(UserAccessContext access)
- listClassesBySchool · method · L31-L41 — @Cacheable(cacheNames = "lmsClassesBySchool", key = "{#access.tenantId(), #schoolId, #access.scopeFingerprint()}") public ClassesBySchoolResponse listClassesBySchool(String schoolId, UserAccessContext access)
- classPayload · method · L43-L43 — private ClassItem classPayload(Classroom c)
- scope · method · L44-L44 — private AccessScopeResponse scope(UserAccessContext access)
- tenant · method · L45-L45 — private String tenant(String value)
