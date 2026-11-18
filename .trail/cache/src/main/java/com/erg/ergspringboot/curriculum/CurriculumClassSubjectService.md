# src/main/java/com/erg/ergspringboot/curriculum/CurriculumClassSubjectService.java

- CurriculumClassSubjectService · class · L19-L114 — @Service public class CurriculumClassSubjectService
- CurriculumClassSubjectService · method · L23-L25 — public CurriculumClassSubjectService(CurriculumClassSubjectAllocationRepository allocations)
- get · method · L27-L34 — @Transactional(readOnly = true) public CurriculumClassSubjectsResponse get(String schoolId, String academicYear, UserAccessContext access, boolean allSchoolAccess)
- replace · method · L41-L100 — @Transactional public CurriculumClassSubjectsResponse replace(String schoolId, String academicYear, CurriculumClassSubjectsRequest request, UserAccessContext access, boolean allSchoolAccess)
- currentVersion · method · L102-L104 — private static long currentVersion(List<CurriculumClassSubjectAllocation> rows)
- toResponse · method · L106-L113 — private static CurriculumClassSubjectsResponse toResponse(String schoolId, String academicYear, List<CurriculumClassSubjectAllocation> rows)
