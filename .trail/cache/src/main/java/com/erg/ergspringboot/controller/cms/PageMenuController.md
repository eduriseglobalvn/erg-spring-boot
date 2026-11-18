# src/main/java/com/erg/ergspringboot/controller/cms/PageMenuController.java

- PageMenuController · class · L13-L43 — @RestController @org.springframework.context.annotation.Profile("prototype") @RequestMapping("/api/v1") public class PageMenuController
- PageMenuController · method · L20-L22 — public PageMenuController(CmsService cmsService)
- page · method · L24-L28 — @GetMapping("/pages/{slug}") @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> page(@PathVariable String slug, HttpServletRequest request)
- menu · method · L30-L34 — @GetMapping("/menus/structure") @ReviewedPublicEndpoint public ApiResponse<Map<String, Object>> menu(HttpServletRequest request)
- ok · method · L36-L38 — private ApiResponse<Map<String, Object>> ok(String message, Map<String, Object> data, HttpServletRequest request)
- requestId · method · L40-L42 — private String requestId(HttpServletRequest request)
