# src/main/java/com/erg/ergspringboot/controller/content/ContentLifecycleController.java

- ContentLifecycleController · class · L18-L38 — @RestController public class ContentLifecycleController
- ContentLifecycleController · method · L22-L24 — public ContentLifecycleController(ContentLifecycleOperations lifecycle)
- transition · method · L26-L37 — @PostMapping("/api/v1/content/{resourceKind}/{resourceId}/lifecycle") @ContentLifecycleTransition public ApiResponse<LifecycleResponse> transition( @PathVariable String resourceKind, @PathVariable String resourceId, @Valid @RequestBody TransitionRequest body, HttpServletRequest request)
