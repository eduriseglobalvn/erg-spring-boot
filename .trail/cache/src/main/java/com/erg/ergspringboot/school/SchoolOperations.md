# src/main/java/com/erg/ergspringboot/school/SchoolOperations.java

- SchoolOperations · class · L11-L58 — @Service public class SchoolOperations
- SchoolOperations · method · L15-L17 — public SchoolOperations(SchoolCommandService commands)
- create · method · L19-L21 — public SchoolResponse create(CreateSchoolRequest request, UserAccessContext access)
- update · method · L23-L25 — public SchoolResponse update(String schoolId, UpdateSchoolRequest request, UserAccessContext access)
- archive · method · L27-L29 — public CommandResult archive(String schoolId, UserAccessContext access)
- restore · method · L31-L33 — public CommandResult restore(String schoolId, UserAccessContext access)
- createAcademicYear · method · L35-L37 — public AcademicYearResponse createAcademicYear(String schoolId, CreateAcademicYearRequest request, UserAccessContext access)
- activateAcademicYear · method · L39-L41 — public AcademicYearResponse activateAcademicYear(String schoolId, String yearId, VersionRequest request, UserAccessContext access)
- closeAcademicYear · method · L43-L45 — public AcademicYearResponse closeAcademicYear(String schoolId, String yearId, VersionRequest request, UserAccessContext access)
- syncDefaultGrades · method · L47-L49 — public GradeSyncResponse syncDefaultGrades(String schoolId, UserAccessContext access)
- createGrade · method · L51-L53 — public GradeResponse createGrade(String schoolId, CreateGradeRequest request, UserAccessContext access)
- updateGrade · method · L55-L57 — public GradeResponse updateGrade(String schoolId, String gradeId, UpdateGradeRequest request, UserAccessContext access)
