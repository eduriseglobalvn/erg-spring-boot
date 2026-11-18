# src/main/java/com/erg/ergspringboot/common/response/school/SchoolResponses.java

- SchoolResponses · class · L6-L29 — public final class SchoolResponses
- SchoolResponses · method · L7-L7 — private SchoolResponses()
- SchoolResponse · struct · L9-L14 — public record SchoolResponse( String id, String name, String slug, String schoolType, String status, String address, String district, String principalName, String contactPhone, String contactEmail, long version, AcademicYearResponse currentAcademicYear, List<GradeResponse> grades )
- AcademicYearResponse · struct · L16-L19 — public record AcademicYearResponse( String id, int startYear, int endYear, String displayName, String status, LocalDate startsOn, LocalDate endsOn, long version )
- GradeResponse · struct · L21-L24 — public record GradeResponse( String id, String academicYearId, String gradeCode, String label, int sortOrder, String status, String source )
- CommandResult · struct · L26-L26 — public record CommandResult(String id, String status, long version)
- GradeSyncResponse · struct · L28-L28 — public record GradeSyncResponse(String academicYearId, int created, int existing, List<GradeResponse> grades)
