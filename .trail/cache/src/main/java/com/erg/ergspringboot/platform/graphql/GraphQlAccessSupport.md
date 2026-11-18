# src/main/java/com/erg/ergspringboot/platform/graphql/GraphQlAccessSupport.java

- GraphQlAccessSupport · class · L16-L162 — @Component public class GraphQlAccessSupport
- GraphQlAccessSupport · method · L21-L23 — public GraphQlAccessSupport(ErgPolicyService policyService)
- currentPrincipal · method · L25-L31 — public ErgPrincipal currentPrincipal()
- verifiedTenantId · method · L33-L40 — public String verifiedTenantId(ErgPrincipal principal, String requestedTenantId)
- assertPermission · method · L42-L50 — public void assertPermission(ErgPrincipal principal, String... allowedPermissions)
- isAllowed · method · L52-L62 — public boolean isAllowed(ErgPrincipal principal, String... allowedPermissions)
- assertEducationUnitScope · method · L64-L78 — public void assertEducationUnitScope(ErgPrincipal principal, String educationUnitId)
- assertClassScope · method · L80-L100 — public void assertClassScope(ErgPrincipal principal, String classId, String schoolId)
- assertClassOrEducationUnitResponseScope · method · L102-L113 — public void assertClassOrEducationUnitResponseScope(ErgPrincipal principal, String classId, String educationUnitId)
- academicYear · method · L115-L121 — public String academicYear(ErgPrincipal principal, String requestedAcademicYear)
- attribute · method · L123-L132 — public String attribute(ErgPrincipal principal, String key)
- csv · method · L134-L143 — public List<String> csv(String value)
- blankToNull · method · L145-L147 — public String blankToNull(String value)
- isWildcardPrincipal · method · L149-L151 — public boolean isWildcardPrincipal(ErgPrincipal principal)
- firstAttribute · method · L153-L161 — private String firstAttribute(ErgPrincipal principal, String... keys)
