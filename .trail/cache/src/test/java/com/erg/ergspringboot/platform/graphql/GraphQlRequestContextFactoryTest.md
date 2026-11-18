# src/test/java/com/erg/ergspringboot/platform/graphql/GraphQlRequestContextFactoryTest.java

- GraphQlRequestContextFactoryTest · class · L18-L107 — class GraphQlRequestContextFactoryTest
- clearSecurityContext · method · L22-L25 — @AfterEach void clearSecurityContext()
- buildsContextFromVerifiedPrincipalAndTreatsHeadersAsRequestedContextOnly · method · L27-L49 — @Test void buildsContextFromVerifiedPrincipalAndTreatsHeadersAsRequestedContextOnly()
- rejectsTenantHeaderThatDoesNotMatchPrincipalTenant · method · L51-L60 — @Test void rejectsTenantHeaderThatDoesNotMatchPrincipalTenant()
- rejectsPortalHeaderThatPrincipalCannotAccess · method · L62-L71 — @Test void rejectsPortalHeaderThatPrincipalCannotAccess()
- rejectsMissingVerifiedPrincipal · method · L73-L78 — @Test void rejectsMissingVerifiedPrincipal()
- authenticate · method · L80-L87 — private void authenticate(ErgPrincipal principal)
- principal · method · L89-L106 — private ErgPrincipal principal(String tenantId, List<String> portals)
