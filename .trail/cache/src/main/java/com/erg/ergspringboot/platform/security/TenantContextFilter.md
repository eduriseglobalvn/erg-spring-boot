# src/main/java/com/erg/ergspringboot/platform/security/TenantContextFilter.java

- TenantContextFilter · class · L26-L68 — @Component @Order(Ordered.LOWEST_PRECEDENCE) public class TenantContextFilter extends OncePerRequestFilter
- doFilterInternal · method · L30-L49 — @Override protected void doFilterInternal( HttpServletRequest request, HttpServletResponse response, FilterChain filterChain ) throws ServletException, IOException
- principal · method · L51-L57 — private ErgPrincipal principal()
- firstPortal · method · L59-L67 — private String firstPortal(List<String> portals)
