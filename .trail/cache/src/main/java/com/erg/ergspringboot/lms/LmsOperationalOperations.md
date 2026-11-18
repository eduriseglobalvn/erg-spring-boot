# src/main/java/com/erg/ergspringboot/lms/LmsOperationalOperations.java

- LmsOperationalOperations · class · L11-L31 — @Service public class LmsOperationalOperations
- LmsOperationalOperations · method · L15-L17 — public LmsOperationalOperations(LmsOperationalCommandService commands)
- createClass · method · L19-L19 — public ClassResponse createClass(String schoolId, CreateClassRequest request, UserAccessContext access)
- updateClass · method · L20-L20 — public ClassResponse updateClass(String schoolId, String classId, UpdateClassRequest request, UserAccessContext access)
- archiveClass · method · L21-L21 — public ClassResponse archiveClass(String schoolId, String classId, Long version, UserAccessContext access)
- createStudent · method · L22-L22 — public StudentResponse createStudent(String schoolId, CreateStudentRequest request, UserAccessContext access)
- updateStudent · method · L23-L23 — public StudentResponse updateStudent(String schoolId, String studentId, UpdateStudentRequest request, UserAccessContext access)
- archiveStudent · method · L24-L24 — public StudentResponse archiveStudent(String schoolId, String studentId, Long version, UserAccessContext access)
- importStudents · method · L25-L25 — public BulkStudentImportResponse importStudents(String schoolId, BulkStudentImportRequest request, String key, UserAccessContext access)
- createSubject · method · L26-L26 — public SubjectResponse createSubject(CreateSubjectRequest request, UserAccessContext access)
- updateSubject · method · L27-L27 — public SubjectResponse updateSubject(String subjectId, UpdateSubjectRequest request, UserAccessContext access)
- archiveSubject · method · L28-L28 — public SubjectResponse archiveSubject(String subjectId, Long version, UserAccessContext access)
- enroll · method · L29-L29 — public EnrollmentResponse enroll(EnrollStudentRequest request, String key, UserAccessContext access)
- bulkEnroll · method · L30-L30 — public BulkEnrollmentResponse bulkEnroll(BulkEnrollRequest request, String key, UserAccessContext access)
