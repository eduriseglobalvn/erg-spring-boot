# src/main/java/com/erg/ergspringboot/platform/security/AccessScopeSet.java

- AccessScopeSet · class · L17-L161 — public final class AccessScopeSet
- AccessScopeSet · method · L30-L34 — private AccessScopeSet(Map<String, List<String>> managedByType, Map<String, String> currentByType)
- of · method · L36-L66 — public static AccessScopeSet of( Map<String, ? extends Collection<String>> managedByType, Map<String, String> currentByType )
- legacy · method · L68-L81 — public static AccessScopeSet legacy( Collection<String> educationUnitIds, Collection<String> classIds, String currentEducationUnitId, String currentClassId )
- managedIds · method · L83-L85 — public List<String> managedIds(String scopeType)
- currentId · method · L87-L89 — public Optional<String> currentId(String scopeType)
- canAccess · method · L91-L96 — public boolean canAccess(String scopeType, String scopeId)
- hasManagedScope · method · L98-L100 — public boolean hasManagedScope(String scopeType)
- managedByType · method · L102-L104 — public Map<String, List<String>> managedByType()
- fingerprint · method · L106-L108 — public String fingerprint()
- equals · method · L110-L115 — @Override public boolean equals(Object other)
- hashCode · method · L117-L120 — @Override public int hashCode()
- normalizeType · method · L122-L125 — private static String normalizeType(String value)
- normalizeId · method · L127-L131 — private static String normalizeId(String value)
- normalizeIds · method · L133-L142 — private static List<String> normalizeIds(Collection<String> values)
- mergeIds · method · L144-L148 — private static List<String> mergeIds(List<String> left, List<String> right)
- fingerprint · method · L150-L160 — private static String fingerprint(Map<String, List<String>> managed, Map<String, String> current)
