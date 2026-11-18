# src/main/java/com/erg/ergspringboot/platform/graphql/GraphQlRequestContextFactory.java

- GraphQlRequestContextFactory · class · L19-L131 — @Component public class GraphQlRequestContextFactory
- from · method · L22-L72 — public GraphQlRequestContext from(HttpHeaders headers, String operationName)
- safeList · method · L74-L76 — private List<String> safeList(List<String> values)
- verifiedPrincipal · method · L78-L86 — private ErgPrincipal verifiedPrincipal()
- assertTenantMatchesPrincipal · method · L88-L92 — private void assertTenantMatchesPrincipal(String requestedTenantId, ErgPrincipal principal)
- assertPortalAllowed · method · L94-L102 — private void assertPortalAllowed(String requestedPortal, ErgPrincipal principal)
- hasBearer · method · L104-L107 — private boolean hasBearer(HttpHeaders headers)
- normalizePortal · method · L109-L112 — private String normalizePortal(String portal)
- first · method · L114-L122 — private String first(String... values)
- firstOrNull · method · L124-L126 — private String firstOrNull(List<String> values)
- trimToNull · method · L128-L130 — private String trimToNull(String value)
