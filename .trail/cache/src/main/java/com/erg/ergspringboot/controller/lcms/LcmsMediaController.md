# src/main/java/com/erg/ergspringboot/controller/lcms/LcmsMediaController.java

- LcmsMediaController · class · L26-L96 — @RestController public class LcmsMediaController
- LcmsMediaController · method · L31-L33 — public LcmsMediaController(LcmsOperations lcms)
- uploadLocal · method · L35-L61 — @PutMapping("/api/v1/lcms/media/upload/quiz-media/{tenantId}/{prefix}/{filename}") @ReviewedPublicEndpoint @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @io.swagger.v3.oas.annotations.media.Content( schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))) public ResponseEntity<Void> uploadLocal( @PathVariable String tenantId, @PathVariable String prefix, @PathVariable String filename, @RequestHeader("Content-Type") String mimeType, HttpServletRequest request ) throws java.io.IOException
- presign · method · L63-L71 — @PostMapping("/api/v1/lcms/media/presign") @LcmsMediaWrite public ApiResponse<MediaPresignResponse> presign( @RequestBody MediaPresignRequest body, HttpServletRequest request )
- commit · method · L73-L87 — @PostMapping("/api/v1/lcms/media/{mediaId}/commit") @LcmsMediaWrite public ApiResponse<MediaCommitResponse> commit( @PathVariable String mediaId, @RequestBody(required = false) MediaCommitRequest body, HttpServletRequest request )
- ok · method · L89-L91 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L93-L95 — private String requestId(HttpServletRequest request)
