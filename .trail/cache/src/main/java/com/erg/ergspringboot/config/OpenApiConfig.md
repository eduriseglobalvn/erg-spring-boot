# src/main/java/com/erg/ergspringboot/config/OpenApiConfig.java

- OpenApiConfig · class · L21-L121 — @Configuration public class OpenApiConfig
- ergOpenApi · method · L55-L70 — @Bean OpenAPI ergOpenApi(@Value("${erg.openapi.server-url:/}") String serverUrl)
- ergPublicAndDeprecatedOperations · method · L73-L76 — @Bean OpenApiCustomizer ergPublicAndDeprecatedOperations()
- customize · method · L78-L90 — static void customize(OpenAPI openApi)
- isPublic · method · L92-L100 — static boolean isPublic(PathItem.HttpMethod method, String path)
- isDeprecatedDuplicate · method · L102-L104 — static boolean isDeprecatedDuplicate(String path)
- AccessRule · struct · L106-L120 — record AccessRule(String method, List<String> patterns, boolean publicAccess)
- publicFor · method · L108-L110 — static AccessRule publicFor(String method, String... patterns)
- protectedFor · method · L112-L114 — static AccessRule protectedFor(String method, String... patterns)
- matches · method · L116-L119 — boolean matches(String httpMethod, String path)
