# src/main/java/com/erg/ergspringboot/platform/security/ErgAuthenticationFilter.java

- ErgAuthenticationFilter · class · L19-L262 — @Component public class ErgAuthenticationFilter extends OncePerRequestFilter
- ErgAuthenticationFilter · method · L30-L32 — public ErgAuthenticationFilter(ErgPrincipalService principalService, ErgSecurityProperties securityProperties)
- ErgAuthenticationFilter · method · L34-L41 — @Autowired public ErgAuthenticationFilter( ErgPrincipalService principalService, ErgSecurityProperties securityProperties, ErgAuthProperties authProperties, SecurityErrorResponseWriter errorWriter)
- ErgAuthenticationFilter · method · L44-L50 — public ErgAuthenticationFilter( ErgPrincipalService principalService, ErgSecurityProperties securityProperties, boolean bffEnabled)
- ErgAuthenticationFilter · method · L52-L61 — ErgAuthenticationFilter( ErgPrincipalService principalService, ErgSecurityProperties securityProperties, boolean bffEnabled, SecurityErrorResponseWriter errorWriter)
- doFilterInternal · method · L63-L89 — @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException
- markBearerAuthenticationFailure · method · L91-L106 — private void markBearerAuthenticationFailure(HttpServletRequest request)
- hasAuthenticationInput · method · L108-L116 — private boolean hasAuthenticationInput(HttpServletRequest request)
- principalFrom · method · L118-L138 — private Optional<ErgPrincipal> principalFrom(HttpServletRequest request)
- withBearerLookupContext · method · L145-L147 — private <T> T withBearerLookupContext(HttpServletRequest request, Supplier<T> lookup)
- withBearerLookupContext · method · L149-L168 — private <T> T withBearerLookupContext( HttpServletRequest request, String resolvedTenantId, Supplier<T> lookup)
- headerPrincipal · method · L170-L214 — private ErgPrincipal headerPrincipal(HttpServletRequest request)
- authenticate · method · L216-L225 — private void authenticate(ErgPrincipal principal)
- canAccessRequestedPortal · method · L227-L233 — private boolean canAccessRequestedPortal(HttpServletRequest request, ErgPrincipal principal)
- isLifecycleRestricted · method · L235-L237 — private boolean isLifecycleRestricted(ErgPrincipal principal)
- isOnboardingRequest · method · L239-L247 — private boolean isOnboardingRequest(HttpServletRequest request)
- bearerToken · method · L249-L256 — private String bearerToken(HttpServletRequest request)
- csvOrDefault · method · L258-L261 — private List<String> csvOrDefault(String value, List<String> fallback)
