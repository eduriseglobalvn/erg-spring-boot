# src/main/java/com/erg/ergspringboot/controller/catalog/ElearningController.java

- ElearningController · class · L17-L72 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping({"/api/v1/elearning", "/api/v1/admin/elearning"}) public class ElearningController
- ElearningController · method · L24-L26 — public ElearningController(CatalogService catalogService)
- categories · method · L28-L31 — @GetMapping("/categories") public ApiResponse<List<Map<String, Object>>> categories(HttpServletRequest request)
- category · method · L33-L36 — @GetMapping("/categories/{slug}") public ApiResponse<Map<String, Object>> category(@PathVariable String slug, HttpServletRequest request)
- level · method · L38-L41 — @GetMapping("/levels/{slug}") public ApiResponse<Map<String, Object>> level(@PathVariable String slug, HttpServletRequest request)
- create · method · L43-L46 — @PostMapping({"/categories", "/levels", "/units"}) public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body, HttpServletRequest request)
- update · method · L48-L51 — @PatchMapping({"/categories/{id}", "/levels/{id}", "/units/{id}"}) public ApiResponse<Map<String, Object>> update(@PathVariable String id, @RequestBody Map<String, Object> body, HttpServletRequest request)
- delete · method · L53-L56 — @DeleteMapping({"/categories/{id}", "/levels/{id}", "/units/{id}"}) public ApiResponse<Map<String, Object>> delete(@PathVariable String id, HttpServletRequest request)
- type · method · L58-L63 — private String type(HttpServletRequest request)
- ok · method · L65-L67 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L69-L71 — private String requestId(HttpServletRequest request)
