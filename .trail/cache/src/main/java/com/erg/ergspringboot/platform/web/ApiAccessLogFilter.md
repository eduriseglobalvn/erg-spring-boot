# src/main/java/com/erg/ergspringboot/platform/web/ApiAccessLogFilter.java

- ApiAccessLogFilter · class · L22-L202 — @Component public class ApiAccessLogFilter extends OncePerRequestFilter
- ApiAccessLogFilter · method · L33-L35 — public ApiAccessLogFilter(@Value("${erg.logging.mask-sensitive:true}") boolean maskSensitive)
- doFilterInternal · method · L37-L70 — @Override protected void doFilterInternal( HttpServletRequest request, HttpServletResponse response, FilterChain filterChain ) throws ServletException, IOException
- shouldNotFilter · method · L72-L81 — @Override protected boolean shouldNotFilter(HttpServletRequest request)
- resolveClientIp · method · L83-L98 — private String resolveClientIp(HttpServletRequest request)
- maskUriPath · method · L100-L115 — private String maskUriPath(String uri)
- isSensitivePathToken · method · L117-L125 — private boolean isSensitivePathToken(String segment)
- firstPresent · method · L127-L134 — private String firstPresent(String... values)
- principalUserId · method · L136-L139 — private String principalUserId()
- principalTenantId · method · L141-L144 — private String principalTenantId()
- principal · method · L146-L152 — private ErgPrincipal principal()
- toText · method · L154-L156 — private String toText(Object value)
- maskQueryString · method · L158-L168 — private String maskQueryString(String queryString)
- maskQueryPair · method · L170-L180 — private String maskQueryPair(String pair)
- isSensitiveQueryParam · method · L182-L193 — private boolean isSensitiveQueryParam(String name)
- decode · method · L195-L201 — private String decode(String value)
