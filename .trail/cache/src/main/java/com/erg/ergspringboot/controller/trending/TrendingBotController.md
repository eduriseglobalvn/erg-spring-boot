# src/main/java/com/erg/ergspringboot/controller/trending/TrendingBotController.java

- TrendingBotController · class · L17-L97 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping("/api/v1") public class TrendingBotController
- TrendingBotController · method · L24-L26 — public TrendingBotController(ModuleWorkflowService workflows)
- trendingReads · method · L28-L32 — @GetMapping({"/trending/healthz", "/trending/ready", "/trending/topics", "/trending/news", "/trending/snapshots", "/trending/feeds", "/trending/discovery-feed", "/trending/history", "/trending/sources", "/trending/stats"}) @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> trendingReads(HttpServletRequest request)
- topic · method · L34-L38 — @GetMapping("/trending/topics/{topic}") @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> topic(@PathVariable String topic, HttpServletRequest request)
- trendingJob · method · L40-L43 — @PostMapping({"/trending/refresh", "/trending/discover"}) public ApiResponse<Map<String, Object>> trendingJob(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request)
- conversations · method · L45-L48 — @GetMapping("/bot/conversations") public ApiResponse<List<Map<String, Object>>> conversations(HttpServletRequest request)
- conversation · method · L50-L53 — @GetMapping("/bot/conversations/{id}") public ApiResponse<Map<String, Object>> conversation(@PathVariable String id, HttpServletRequest request)
- send · method · L55-L58 — @PostMapping("/bot/conversations/{id}/send") public ApiResponse<Map<String, Object>> send(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body, HttpServletRequest request)
- wizard · method · L60-L63 — @GetMapping("/bot/conversations/{id}/wizard") public ApiResponse<Map<String, Object>> wizard(@PathVariable String id, HttpServletRequest request)
- link · method · L65-L68 — @PostMapping("/bot/link") public ApiResponse<Map<String, Object>> link(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request)
- linkCode · method · L70-L73 — @GetMapping("/bot/link/{code}") public ApiResponse<Map<String, Object>> linkCode(@PathVariable String code, HttpServletRequest request)
- accounts · method · L75-L78 — @GetMapping("/bot/accounts") public ApiResponse<List<Map<String, Object>>> accounts(HttpServletRequest request)
- deleteAccount · method · L80-L83 — @DeleteMapping("/bot/accounts/{id}") public ApiResponse<Map<String, Object>> deleteAccount(@PathVariable String id, HttpServletRequest request)
- ok · method · L85-L87 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L89-L91 — private String requestId(HttpServletRequest request)
- last · method · L93-L96 — private String last(HttpServletRequest request)
