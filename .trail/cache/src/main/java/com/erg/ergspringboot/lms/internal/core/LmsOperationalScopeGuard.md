# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsOperationalScopeGuard.java

- LmsOperationalScopeGuard · class · L22-L76 — final class LmsOperationalScopeGuard
- LmsOperationalScopeGuard · method · L29-L35 — LmsOperationalScopeGuard(ClassroomRepository classrooms, StudentRepository students, SubjectRepository subjects, EducationUnitRepository schools)
- scopedClass · method · L37-L42 — Classroom scopedClass(UserAccessContext access, String classId, String schoolId)
- classroom · method · L44-L47 — Classroom classroom(UserAccessContext access, String id)
- student · method · L49-L52 — Student student(UserAccessContext access, String id)
- subject · method · L54-L57 — Subject subject(UserAccessContext access, String id)
- school · method · L59-L62 — EducationUnit school(UserAccessContext access, String id)
- assertSchool · method · L64-L68 — void assertSchool(UserAccessContext access, String schoolId)
- assertSubjectScope · method · L70-L75 — void assertSubjectScope(UserAccessContext access, Subject subject)
