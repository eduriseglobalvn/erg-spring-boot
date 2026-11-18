# src/main/java/com/erg/ergspringboot/controller/crawler/RssBlacklistController.java

- RssBlacklistController · class · L17-L80 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping("/api/v1") public class RssBlacklistController
- RssBlacklistController · method · L24-L26 — public RssBlacklistController(ModuleWorkflowService workflows)
- feeds · method · L28-L31 — @GetMapping({"/rss/feeds", "/rss/feeds/peek"}) public ApiResponse<List<Map<String, Object>>> feeds(HttpServletRequest request)
- createFeed · method · L33-L36 — @PostMapping({"/rss/feeds", "/rss/feeds/preview", "/rss/feeds/trigger", "/rss/feeds/create-selective"}) public ApiResponse<Map<String, Object>> createFeed(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request)
- feed · method · L38-L41 — @GetMapping("/rss/feeds/{id}") public ApiResponse<Map<String, Object>> feed(@PathVariable String id, HttpServletRequest request)
- updateFeed · method · L43-L46 — @PutMapping("/rss/feeds/{id}") public ApiResponse<Map<String, Object>> updateFeed(@PathVariable String id, @RequestBody Map<String, Object> body, HttpServletRequest request)
- deleteFeed · method · L48-L51 — @DeleteMapping("/rss/feeds/{id}") public ApiResponse<Map<String, Object>> deleteFeed(@PathVariable String id, HttpServletRequest request)
- refreshFeed · method · L53-L56 — @PostMapping("/rss/feeds/{id}/refresh") public ApiResponse<Map<String, Object>> refreshFeed(@PathVariable String id, HttpServletRequest request)
- blacklist · method · L58-L61 — @GetMapping("/blacklist") public ApiResponse<List<Map<String, Object>>> blacklist(HttpServletRequest request)
- createBlacklist · method · L63-L66 — @PostMapping("/blacklist") public ApiResponse<Map<String, Object>> createBlacklist(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request)
- deleteBlacklist · method · L68-L71 — @DeleteMapping("/blacklist/{id}") public ApiResponse<Map<String, Object>> deleteBlacklist(@PathVariable String id, HttpServletRequest request)
- ok · method · L73-L75 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L77-L79 — private String requestId(HttpServletRequest request)
