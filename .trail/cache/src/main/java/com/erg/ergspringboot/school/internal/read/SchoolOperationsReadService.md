# src/main/java/com/erg/ergspringboot/school/internal/read/SchoolOperationsReadService.java

- SchoolOperationsReadService · class · L36-L209 — @Service public class SchoolOperationsReadService
- SchoolOperationsReadService · method · L50-L58 — public SchoolOperationsReadService(SchoolOperationsReadRepository readRepository, EducationUnitRepository unitRepository, SchoolOperationalProfileRepository profileRepository, SchoolAcademicYearRepository yearRepository, SchoolGradeRepository gradeRepository, ClassroomRepository classroomRepository, StudentRepository studentRepository, SubjectRepository subjectRepository)
- directory · method · L60-L71 — @Transactional(readOnly = true) @Cacheable(cacheNames = "lcmsSchoolDirectory", key = "{#tenantId, #schoolIds, #allScope, #search, #status, #schoolType, #page, #size}") public SchoolDirectoryWorkspace directory(String tenantId, Collection<String> schoolIds, boolean allScope, String search, String status, String schoolType, Integer page, Integer size)
- operations · method · L73-L78 — @Transactional(readOnly = true) public SchoolOperationsWorkspace operations(String tenantId, String schoolId, boolean canCreate, boolean canUpdate, boolean canArchive, boolean canManageClasses)
- operations · method · L80-L149 — @Transactional(readOnly = true) @Cacheable( cacheNames = "lcmsSchoolOperations", key = "{#tenantId, #schoolId, #canCreate, #canUpdate, #canArchive, #canManageClasses, #selectedFields}" ) public SchoolOperationsWorkspace operations(String tenantId, String schoolId, boolean canCreate, boolean canUpdate, boolean canArchive, boolean canManageClasses, java.util.Set<String> selectedFields)
- directoryItem · method · L151-L155 — private SchoolDirectoryItem directoryItem(SchoolDirectoryRowProjection row)
- yearResponse · method · L157-L160 — private AcademicYearResponse yearResponse(SchoolAcademicYear year)
- gradeResponse · method · L162-L165 — private GradeResponse gradeResponse(SchoolGrade grade)
- classResponse · method · L167-L171 — private SchoolClass classResponse(Classroom classroom, Map<String, Long> studentsByClass)
- studentResponse · method · L173-L182 — private SchoolStudent studentResponse( Student student, Map<String, Classroom> classroomById, Map<String, List<String>> subjectIdsByStudent)
- subjectResponse · method · L184-L187 — private SchoolSubject subjectResponse(Subject subject, Map<String, Long> studentsBySubject)
- assignedSubjectIds · method · L189-L195 — private List<String> assignedSubjectIds(Student student, List<Subject> subjects)
- bounded · method · L197-L204 — private <T> List<T> bounded(List<T> rows, int maximum, String section)
- lower · method · L206-L206 — private String lower(String value)
- upper · method · L207-L207 — private String upper(String value)
- value · method · L208-L208 — private long value(Number value)
