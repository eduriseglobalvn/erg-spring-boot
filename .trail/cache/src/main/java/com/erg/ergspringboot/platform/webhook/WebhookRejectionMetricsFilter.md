# src/main/java/com/erg/ergspringboot/platform/webhook/WebhookRejectionMetricsFilter.java

- WebhookRejectionMetricsFilter · class · L17-L59 — @Component public class WebhookRejectionMetricsFilter extends OncePerRequestFilter
- WebhookRejectionMetricsFilter · method · L21-L23 — public WebhookRejectionMetricsFilter(WebhookInboxService inbox)
- shouldNotFilter · method · L25-L28 — @Override protected boolean shouldNotFilter(HttpServletRequest request)
- doFilterInternal · method · L30-L41 — @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException
- reason · method · L43-L51 — static String reason(int status)
- provider · method · L53-L58 — private static String provider(HttpServletRequest request)
