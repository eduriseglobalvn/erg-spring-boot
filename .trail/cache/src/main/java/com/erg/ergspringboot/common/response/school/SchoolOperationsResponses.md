# src/main/java/com/erg/ergspringboot/common/response/school/SchoolOperationsResponses.java

- SchoolOperationsResponses · class · L7-L47 — public final class SchoolOperationsResponses
- SchoolOperationsResponses · method · L8-L8 — private SchoolOperationsResponses()
- SchoolDirectoryWorkspace · struct · L10-L13 — public record SchoolDirectoryWorkspace( List<SchoolDirectoryItem> items, int page, int size, long totalItems, int totalPages, boolean hasNext, boolean hasPrevious )
- SchoolDirectoryItem · struct · L15-L18 — public record SchoolDirectoryItem( String id, String name, String slug, String schoolType, String status, String district, String academicYear, long classCount, long studentCount, long version )
- SchoolOperationsWorkspace · struct · L20-L25 — public record SchoolOperationsWorkspace( SchoolOperationsProfile school, SchoolOperationsSummary summary, List<AcademicYearResponse> academicYears, List<GradeResponse> grades, List<SchoolClass> classes, List<SchoolStudent> students, List<SchoolSubject> subjects, SchoolOperationsPermissions permissions )
- SchoolOperationsProfile · struct · L27-L31 — public record SchoolOperationsProfile( String id, String name, String slug, String schoolType, String status, String address, String district, String principalName, String contactPhone, String contactEmail, String currentAcademicYearId, long version )
- SchoolOperationsSummary · struct · L33-L33 — public record SchoolOperationsSummary(long classCount, long activeClassCount, long studentCount, int gradeCount)
- SchoolClass · struct · L35-L35 — public record SchoolClass(String id, String name, String grade, String homeroomTeacher, long studentCount, String status)
- SchoolStudent · struct · L37-L40 — public record SchoolStudent( String id, String code, String fullName, String birthDate, String grade, String className, String guardianPhone, List<String> subjectIds, String status, Double averageScore )
- SchoolSubject · struct · L42-L42 — public record SchoolSubject(String id, String name, String code, long studentCount, int teacherCount)
- SchoolOperationsPermissions · struct · L44-L46 — public record SchoolOperationsPermissions( boolean canCreateSchool, boolean canUpdateSchool, boolean canArchiveSchool, boolean canManageClasses )
