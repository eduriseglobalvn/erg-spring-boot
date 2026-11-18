# src/main/java/com/erg/ergspringboot/controller/lcms/LcmsQuizBundleController.java

- LcmsQuizBundleController · class · L33-L155 — @RestController public class LcmsQuizBundleController
- LcmsQuizBundleController · method · L38-L40 — public LcmsQuizBundleController(LcmsOperations lcms)
- exportActive · method · L42-L51 — @GetMapping("/api/v1/lcms/quizzes/{quizId}/bundle") @LcmsQuizBundleRead public ResponseEntity<ApiResponse<LcmsQuizBundleResponse>> exportActive( @PathVariable String quizId, HttpServletRequest request )
- exportVersion · method · L53-L62 — @GetMapping("/api/v1/lcms/quiz-versions/{quizVersionId}/bundle") @LcmsQuizBundleRead public ResponseEntity<ApiResponse<LcmsQuizBundleResponse>> exportVersion( @PathVariable String quizVersionId, HttpServletRequest request )
- manifest · method · L64-L73 — @GetMapping("/api/v1/lcms/quiz-packages/{packageId}/manifest") @LcmsQuizBundleRead public ResponseEntity<ApiResponse<LcmsQuizPackageManifest>> manifest( @PathVariable String packageId, HttpServletRequest request )
- download · method · L75-L92 — @GetMapping("/api/v1/lcms/quiz-packages/{packageId}/download") @LcmsQuizBundleRead public ResponseEntity<Void> download( @PathVariable String packageId, HttpServletRequest request )
- updates · method · L94-L107 — @GetMapping("/api/v1/lcms/quiz-packages/updates") @LcmsQuizBundleRead public ResponseEntity<ApiResponse<LcmsQuizPackageUpdateFeedResponse>> updates( @RequestParam String quizId, @RequestParam(required = false, defaultValue = "stable") String channel, @RequestParam(required = false) Integer currentVersion, @RequestParam(required = false) String runtimeVersion, HttpServletRequest request )
- revoke · method · L109-L118 — @PostMapping("/api/v1/lcms/quiz-packages/{packageId}/revoke") @LcmsQuizPublish public ApiResponse<LcmsQuizBundleResponse.RevokeResponse> revoke( @PathVariable String packageId, @Valid @RequestBody LcmsQuizBundleRevokeRequest body, HttpServletRequest request )
- ok · method · L120-L122 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- cached · method · L124-L136 — private <T> ResponseEntity<ApiResponse<T>> cached( String message, T data, String etagValue, HttpServletRequest request )
- quote · method · L138-L141 — private String quote(String value)
- matches · method · L143-L150 — private boolean matches(String header, String etag)
- requestId · method · L152-L154 — private String requestId(HttpServletRequest request)
