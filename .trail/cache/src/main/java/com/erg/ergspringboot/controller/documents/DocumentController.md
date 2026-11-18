# src/main/java/com/erg/ergspringboot/controller/documents/DocumentController.java

- DocumentController · class · L22-L85 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping("/api/v1/documents") public class DocumentController
- DocumentController · method · L29-L31 — public DocumentController(DocumentService documentService)
- upload · method · L33-L39 — @PostMapping public ApiResponse<Map<String, Object>> upload(@Valid @RequestBody(required = false) UploadDocumentRequest body, HttpServletRequest request)
- list · method · L41-L44 — @GetMapping public ApiResponse<List<Map<String, Object>>> list(HttpServletRequest request)
- get · method · L46-L49 — @GetMapping("/{id}") public ApiResponse<Map<String, Object>> get(@PathVariable String id, HttpServletRequest request)
- file · method · L51-L54 — @GetMapping("/{id}/file") public ApiResponse<Map<String, Object>> file(@PathVariable String id, HttpServletRequest request)
- update · method · L56-L62 — @PatchMapping("/{id}") public ApiResponse<Map<String, Object>> update(@PathVariable String id, @Valid @RequestBody UpdateDocumentRequest body, HttpServletRequest request)
- delete · method · L64-L67 — @DeleteMapping("/{id}") public ApiResponse<Map<String, Object>> delete(@PathVariable String id, HttpServletRequest request)
- ok · method · L69-L71 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- userId · method · L73-L76 — private String userId()
- tenantId · method · L78-L80 — private String tenantId()
- requestId · method · L82-L84 — private String requestId(HttpServletRequest request)
