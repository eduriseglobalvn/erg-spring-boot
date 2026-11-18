# src/main/java/com/erg/ergspringboot/controller/organization/EducationUnitController.java

- EducationUnitController · class · L12-L30 — @RestController @RequestMapping({"/api/v1/education-units", "/api/v1/centers"}) public class EducationUnitController
- EducationUnitController · method · L18-L20 — public EducationUnitController(OrganizationOperations organization)
- listEducationUnits · method · L22-L25 — @GetMapping public ApiResponse<EducationUnitListResponse> listEducationUnits(HttpServletRequest request)
- requestId · method · L27-L29 — private String requestId(HttpServletRequest request)
