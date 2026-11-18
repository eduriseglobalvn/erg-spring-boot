# src/main/java/com/erg/ergspringboot/platform/security/UserAccessContext.java

- UserAccessContext · struct · L9-L124 — public record UserAccessContext( String userId, String tenantId, List<String> managedEducationUnitIds, List<String> managedClassIds, String currentEducationUnitId, String currentClassId, @JsonIgnore AccessScopeSet scopeSet )
- UserAccessContext · method · L19-L31 — public UserAccessContext( String userId, String tenantId, List<String> managedEducationUnitIds, List<String> managedClassIds, String currentEducationUnitId, String currentClassId )
- from · method · L44-L65 — public static UserAccessContext from(HttpServletRequest request)
- canAccessEducationUnit · method · L67-L70 — public boolean canAccessEducationUnit(String educationUnitId)
- canAccessClass · method · L72-L74 — public boolean canAccessClass(String classId)
- hasManagedEducationUnitScope · method · L76-L78 — public boolean hasManagedEducationUnitScope()
- hasManagedClassScope · method · L80-L82 — public boolean hasManagedClassScope()
- scopeFingerprint · method · L84-L86 — public String scopeFingerprint()
- principal · method · L88-L96 — private static ErgPrincipal principal()
- first · method · L98-L105 — private static String first(String... values)
- firstOrNull · method · L107-L109 — private static String firstOrNull(List<String> values)
- scopedSelection · method · L111-L123 — private static String scopedSelection(String requested, List<String> managedIds)
