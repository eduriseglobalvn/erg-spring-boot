# src/main/java/com/erg/ergspringboot/platform/security/ErgPolicyService.java

- ErgPolicyService · class · L8-L129 — @Service public class ErgPolicyService
- decide · method · L27-L43 — public Map<String, Object> decide(ErgPrincipal principal, String permission, String portal, String tenantId)
- isAllowed · method · L45-L48 — public boolean isAllowed(ErgPrincipal principal, String permission, String portal, String tenantId)
- isAllowedAny · method · L54-L70 — public boolean isAllowedAny( ErgPrincipal principal, String portal, String tenantId, List<String> permissions )
- matrix · method · L72-L80 — public Map<String, Object> matrix()
- matchesAny · method · L83-L87 — private boolean matchesAny(ErgPrincipal principal, List<String> permissions, String required)
- matchesAny · method · L89-L91 — private boolean matchesAny(List<String> permissions, String required)
- matches · method · L93-L104 — private boolean matches(String grant, String required)
- expand · method · L106-L111 — private List<String> expand(List<String> permissions)
- expanded · method · L113-L124 — private List<String> expanded(String permission, int depth)
- grants · method · L126-L128 — private List<String> grants(ErgPrincipal principal)
