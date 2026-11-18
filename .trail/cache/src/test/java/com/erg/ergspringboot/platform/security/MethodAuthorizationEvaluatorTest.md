# src/test/java/com/erg/ergspringboot/platform/security/MethodAuthorizationEvaluatorTest.java

- MethodAuthorizationEvaluatorTest · class · L11-L61 — class MethodAuthorizationEvaluatorTest
- acceptsWildcardAndExpandedAliasThroughTheCanonicalPolicy · method · L16-L22 — @Test void acceptsWildcardAndExpandedAliasThroughTheCanonicalPolicy()
- explicitDenyWinsAcrossAlternativePermissions · method · L24-L32 — @Test void explicitDenyWinsAcrossAlternativePermissions()
- rejectsMissingOrForeignPrincipal · method · L34-L40 — @Test void rejectsMissingOrForeignPrincipal()
- rejectsPrincipalWithoutVerifiedTenantIdentity · method · L42-L49 — @Test void rejectsPrincipalWithoutVerifiedTenantIdentity()
- authentication · method · L51-L53 — private UsernamePasswordAuthenticationToken authentication(ErgPrincipal principal)
- principal · method · L55-L60 — private ErgPrincipal principal(List<String> permissions, List<String> deniedPermissions)
