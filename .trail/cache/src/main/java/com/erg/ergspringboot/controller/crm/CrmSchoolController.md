# src/main/java/com/erg/ergspringboot/controller/crm/CrmSchoolController.java

- CrmSchoolController · class · L16-L56 — @RestController @RequestMapping("/api/v1/crm") public class CrmSchoolController
- CrmSchoolController · method · L22-L24 — public CrmSchoolController(CrmOperations crmSchoolService)
- schoolsBySeo · method · L26-L36 — @GetMapping("/seo/{seoId}/schools") public ApiResponse<CrmSchoolListResponse> schoolsBySeo( @PathVariable String seoId, @RequestParam(defaultValue = "true") boolean signed, HttpServletRequest request )
- performance · method · L38-L47 — @GetMapping("/seo/{seoId}/performance") public ApiResponse<CrmSchoolPerformanceResponse> performance( @PathVariable String seoId, @RequestParam OffsetDateTime from, @RequestParam OffsetDateTime to, HttpServletRequest request )
- ok · method · L49-L51 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L53-L55 — private String requestId(HttpServletRequest request)
