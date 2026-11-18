# src/main/java/com/erg/ergspringboot/curriculum/CurriculumTeachingPlanService.java

- CurriculumTeachingPlanService · class · L13-L83 — @Service public class CurriculumTeachingPlanService
- CurriculumTeachingPlanService · method · L17-L19 — public CurriculumTeachingPlanService(CurriculumTeachingPlanSettingRepository settings)
- get · method · L21-L29 — @Transactional(readOnly = true) public CurriculumTeachingPlanResponse get(String schoolId, String subjectId, String academicYear, UserAccessContext access, boolean allSchoolAccess)
- upsert · method · L31-L67 — @Transactional public CurriculumTeachingPlanResponse upsert(String schoolId, String subjectId, String academicYear, CurriculumTeachingPlanRequest request, UserAccessContext access, boolean allSchoolAccess)
- requireScope · method · L69-L73 — static void requireScope(String schoolId, UserAccessContext access, boolean allSchoolAccess)
- toResponse · method · L75-L82 — private static CurriculumTeachingPlanResponse toResponse(CurriculumTeachingPlanSetting setting)
