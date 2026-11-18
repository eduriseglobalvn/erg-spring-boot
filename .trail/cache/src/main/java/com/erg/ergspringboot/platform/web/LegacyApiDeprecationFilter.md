# src/main/java/com/erg/ergspringboot/platform/web/LegacyApiDeprecationFilter.java

- LegacyApiDeprecationFilter · class · L18-L60 — @Component @Order(Ordered.HIGHEST_PRECEDENCE + 30) public class LegacyApiDeprecationFilter extends OncePerRequestFilter
- LegacyApiDeprecationFilter · method · L25-L28 — public LegacyApiDeprecationFilter(LegacyApiRegistry routes, MeterRegistry meters)
- doFilterInternal · method · L30-L38 — @Override protected void doFilterInternal( HttpServletRequest request, HttpServletResponse response, FilterChain filterChain ) throws ServletException, IOException
- apply · method · L40-L59 — private void apply( LegacyApiRegistry.LegacyRoute route, HttpServletRequest request, HttpServletResponse response )
