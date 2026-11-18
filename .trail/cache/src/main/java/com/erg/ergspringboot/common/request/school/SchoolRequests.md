# src/main/java/com/erg/ergspringboot/common/request/school/SchoolRequests.java

- SchoolRequests · class · L11-L59 — public final class SchoolRequests
- SchoolRequests · method · L12-L12 — private SchoolRequests()
- CreateSchoolRequest · struct · L14-L24 — public record CreateSchoolRequest( @NotBlank @Size(max = 255) String name, @NotBlank String schoolType, @NotNull @Min(2000) @Max(2200) Integer academicYearStart, @Size(max = 500) String address, @Size(max = 255) String district, @Size(max = 255) String principalName, @Size(max = 50) String contactPhone, @Email @Size(max = 255) String contactEmail, String status )
- UpdateSchoolRequest · struct · L26-L36 — public record UpdateSchoolRequest( @NotNull Long version, @Size(max = 255) String name, String schoolType, @Size(max = 500) String address, @Size(max = 255) String district, @Size(max = 255) String principalName, @Size(max = 50) String contactPhone, @Email @Size(max = 255) String contactEmail, String status )
- CreateAcademicYearRequest · struct · L38-L43 — public record CreateAcademicYearRequest( @NotNull @Min(2000) @Max(2200) Integer startYear, LocalDate startsOn, LocalDate endsOn, Boolean activate )
- VersionRequest · struct · L45-L45 — public record VersionRequest(@NotNull Long version)
- CreateGradeRequest · struct · L47-L52 — public record CreateGradeRequest( @NotBlank @Size(max = 32) String gradeCode, @NotBlank @Size(max = 100) String label, @NotNull Integer sortOrder, String status )
- UpdateGradeRequest · struct · L54-L58 — public record UpdateGradeRequest( @Size(max = 100) String label, Integer sortOrder, String status )
