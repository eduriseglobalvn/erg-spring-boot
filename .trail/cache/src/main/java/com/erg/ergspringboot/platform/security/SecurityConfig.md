# src/main/java/com/erg/ergspringboot/platform/security/SecurityConfig.java

- SecurityConfig · class · L23-L289 — @Configuration @EnableMethodSecurity public class SecurityConfig
- SecurityConfig · method · L38-L50 — public SecurityConfig( ErgAuthenticationFilter authenticationFilter, PermissionAuthorizationManager permissions, SecurityErrorResponseWriter errorWriter, PrometheusAccessRequestMatcher prometheusAccessRequestMatcher, ErgAuthProperties authProperties )
- securityFilterChain · method · L52-L276 — @Bean SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception
- userDetailsService · method · L278-L283 — @Bean UserDetailsService userDetailsService()
- requestPath · method · L285-L288 — @SuppressWarnings("unused") private String requestPath(HttpServletRequest request)
