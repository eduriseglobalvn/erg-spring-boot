# src/main/java/com/erg/ergspringboot/controller/catalog/CourseController.java

- CourseController · class · L18-L80 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping("/api/v1/courses") public class CourseController
- CourseController · method · L25-L27 — public CourseController(CatalogService catalogService)
- list · method · L29-L33 — @GetMapping @ReviewedPublicEndpoint public ApiResponse<List<Map<String, Object>>> list(HttpServletRequest request)
- create · method · L35-L38 — @PostMapping public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body, HttpServletRequest request)
- bySubdomain · method · L40-L44 — @GetMapping("/subdomain/{subdomain}") @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> bySubdomain(@PathVariable String subdomain, HttpServletRequest request)
- detail · method · L46-L50 — @GetMapping("/{id}") @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> detail(@PathVariable String id, HttpServletRequest request)
- schema · method · L52-L56 — @GetMapping("/{id}/schema") @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> schema(@PathVariable String id, HttpServletRequest request)
- update · method · L58-L61 — @PatchMapping({"/{id}", "/{id}/theme"}) public ApiResponse<Map<String, Object>> update(@PathVariable String id, @RequestBody Map<String, Object> body, HttpServletRequest request)
- reorder · method · L63-L66 — @PostMapping("/{id}/lessons/reorder") public ApiResponse<Map<String, Object>> reorder(@PathVariable String id, @RequestBody Map<String, Object> body, HttpServletRequest request)
- delete · method · L68-L71 — @DeleteMapping("/{id}") public ApiResponse<Map<String, Object>> delete(@PathVariable String id, HttpServletRequest request)
- ok · method · L73-L75 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L77-L79 — private String requestId(HttpServletRequest request)
