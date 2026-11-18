# src/main/java/com/erg/ergspringboot/controller/lcms/SchoolCommandController.java

- SchoolCommandController · class · L26-L115 — @RestController @RequestMapping("/api/v1/lcms/schools") public class SchoolCommandController
- SchoolCommandController · method · L31-L33 — public SchoolCommandController(SchoolOperations operations)
- create · method · L35-L40 — @PostMapping @LcmsSchoolCreate @ResponseStatus(HttpStatus.CREATED) public ApiResponse<SchoolResponse> create(@Valid @RequestBody CreateSchoolRequest body, HttpServletRequest request)
- replace · method · L42-L47 — @PutMapping("/{schoolId}") @LcmsSchoolUpdate public ApiResponse<SchoolResponse> replace(@PathVariable String schoolId, @Valid @RequestBody UpdateSchoolRequest body, HttpServletRequest request)
- patch · method · L49-L54 — @PatchMapping("/{schoolId}") @LcmsSchoolUpdate public ApiResponse<SchoolResponse> patch(@PathVariable String schoolId, @Valid @RequestBody UpdateSchoolRequest body, HttpServletRequest request)
- archive · method · L56-L60 — @DeleteMapping("/{schoolId}") @LcmsSchoolArchive public ApiResponse<CommandResult> archive(@PathVariable String schoolId, HttpServletRequest request)
- restore · method · L62-L66 — @PostMapping("/{schoolId}/restore") @LcmsSchoolArchive public ApiResponse<CommandResult> restore(@PathVariable String schoolId, HttpServletRequest request)
- createYear · method · L68-L74 — @PostMapping("/{schoolId}/academic-years") @LcmsSchoolUpdate @ResponseStatus(HttpStatus.CREATED) public ApiResponse<AcademicYearResponse> createYear(@PathVariable String schoolId, @Valid @RequestBody CreateAcademicYearRequest body, HttpServletRequest request)
- activateYear · method · L76-L81 — @PostMapping("/{schoolId}/academic-years/{yearId}/activate") @LcmsSchoolUpdate public ApiResponse<AcademicYearResponse> activateYear(@PathVariable String schoolId, @PathVariable String yearId, @Valid @RequestBody VersionRequest body, HttpServletRequest request)
- closeYear · method · L83-L88 — @PostMapping("/{schoolId}/academic-years/{yearId}/close") @LcmsSchoolUpdate public ApiResponse<AcademicYearResponse> closeYear(@PathVariable String schoolId, @PathVariable String yearId, @Valid @RequestBody VersionRequest body, HttpServletRequest request)
- syncGrades · method · L90-L94 — @PostMapping("/{schoolId}/grades/sync-defaults") @LcmsSchoolUpdate public ApiResponse<GradeSyncResponse> syncGrades(@PathVariable String schoolId, HttpServletRequest request)
- createGrade · method · L96-L102 — @PostMapping("/{schoolId}/grades") @LcmsClassManage @ResponseStatus(HttpStatus.CREATED) public ApiResponse<GradeResponse> createGrade(@PathVariable String schoolId, @Valid @RequestBody CreateGradeRequest body, HttpServletRequest request)
- updateGrade · method · L104-L109 — @PatchMapping("/{schoolId}/grades/{gradeId}") @LcmsClassManage public ApiResponse<GradeResponse> updateGrade(@PathVariable String schoolId, @PathVariable String gradeId, @Valid @RequestBody UpdateGradeRequest body, HttpServletRequest request)
- success · method · L111-L114 — private <T> ApiResponse<T> success(int status, String message, T data, HttpServletRequest request)
