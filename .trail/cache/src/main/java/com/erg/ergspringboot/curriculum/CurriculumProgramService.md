# src/main/java/com/erg/ergspringboot/curriculum/CurriculumProgramService.java

- CurriculumProgramService · class · L18-L106 — @Service public class CurriculumProgramService
- CurriculumProgramService · method · L23-L26 — public CurriculumProgramService(CurriculumProgramRepository programs, CurriculumProgramRowRepository rows)
- get · method · L28-L38 — @Transactional(readOnly = true) public CurriculumProgramResponse get(String subjectId, String levelId, String academicYear, UserAccessContext access)
- upsert · method · L40-L72 — @Transactional public CurriculumProgramResponse upsert(String subjectId, String levelId, String academicYear, CurriculumProgramRequest request, UserAccessContext access)
- normalizeId · method · L74-L80 — private static String normalizeId(String id)
- toRow · method · L82-L97 — private CurriculumProgramRow toRow(CurriculumProgramRowRequest request, CurriculumProgram program, UserAccessContext access, int index)
- toResponse · method · L99-L105 — private static CurriculumProgramResponse toResponse(CurriculumProgram program, List<CurriculumProgramRow> rows)
