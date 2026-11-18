# src/main/java/com/erg/ergspringboot/controller/ai/AiContentController.java

- AiContentController · class · L16-L70 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping("/api/v1/ai-content") public class AiContentController
- AiContentController · method · L23-L25 — public AiContentController(ModuleWorkflowService workflows)
- generate · method · L27-L30 — @PostMapping({"/generate", "/refine"}) public ApiResponse<Map<String, Object>> generate(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request)
- status · method · L32-L35 — @GetMapping("/status/{jobId}") public ApiResponse<Map<String, Object>> status(@PathVariable String jobId, HttpServletRequest request)
- reads · method · L37-L40 — @GetMapping({"/history", "/templates", "/provider-health", "/keys/my", "/keys/dashboard"}) public ApiResponse<Map<String, Object>> reads(HttpServletRequest request)
- createKey · method · L42-L46 — @PostMapping("/keys") public ApiResponse<Map<String, Object>> createKey(@RequestBody Map<String, Object> body, HttpServletRequest request)
- deleteKey · method · L48-L51 — @DeleteMapping("/keys/{id}") public ApiResponse<Map<String, Object>> deleteKey(@PathVariable String id, HttpServletRequest request)
- keyAction · method · L53-L56 — @PostMapping("/keys/{id}/{action:test|select|reactivate}") public ApiResponse<Map<String, Object>> keyAction(@PathVariable String id, @PathVariable String action, HttpServletRequest request)
- ok · method · L58-L60 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L62-L64 — private String requestId(HttpServletRequest request)
- last · method · L66-L69 — private String last(HttpServletRequest request)
