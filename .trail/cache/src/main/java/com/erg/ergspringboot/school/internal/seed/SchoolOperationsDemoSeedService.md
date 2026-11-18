# src/main/java/com/erg/ergspringboot/school/internal/seed/SchoolOperationsDemoSeedService.java

- SchoolOperationsDemoSeedService · class · L28-L214 — @Service public class SchoolOperationsDemoSeedService
- SchoolOperationsDemoSeedService · method · L40-L54 — public SchoolOperationsDemoSeedService( SchoolOperationalProfileRepository profileRepository, SchoolCommandService commandService, UserRepository userRepository, ClassroomRepository classroomRepository, StudentRepository studentRepository, SubjectRepository subjectRepository )
- seedIfEmpty · method · L56-L65 — public int seedIfEmpty(String tenantId)
- createSchoolsWhenEmpty · method · L67-L84 — private int createSchoolsWhenEmpty(String tenantId)
- seedSchoolDataset · method · L86-L97 — private void seedSchoolDataset(SchoolOperationalProfile profile, int schoolIndex)
- enrichProfile · method · L99-L105 — private void enrichProfile(SchoolOperationalProfile profile, int index)
- seedClassroom · method · L107-L122 — private Classroom seedClassroom(SchoolOperationalProfile profile, String grade, int section, int schoolIndex)
- seedStudents · method · L124-L140 — private void seedStudents(SchoolOperationalProfile profile, Classroom classroom, int schoolIndex)
- buildStudent · method · L142-L166 — private Student buildStudent( SchoolOperationalProfile profile, Classroom classroom, int studentNumber, int schoolIndex, String id )
- seedSubjects · method · L168-L182 — private void seedSubjects(SchoolOperationalProfile profile)
- gradesFor · method · L184-L191 — private List<String> gradesFor(String schoolType)
- className · method · L193-L197 — private String className(String schoolType, String grade, int section)
- seedId · method · L199-L201 — private String seedId(String prefix, String parent, String suffix)
- blank · method · L203-L203 — private boolean blank(String value)
- school · method · L205-L208 — private CreateSchoolRequest school(String name, String type, String district)
