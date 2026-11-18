# src/main/java/com/erg/ergspringboot/common/response/sessions/SessionResponses.java

- SessionResponses · class · L7-L79 — public final class SessionResponses
- SessionResponses · method · L9-L10 — private SessionResponses()
- SessionContextResponse · struct · L12-L23 — public record SessionContextResponse( @JsonProperty("session_id") String sessionId, @JsonProperty("user_id") String userId, @JsonProperty("tenant_id") String tenantId, @JsonProperty("device_id") String deviceId, @JsonProperty("ip_address") String ipAddress, boolean active, List<String> roles, String expiresAt, String lastActiveAt )
- SessionBootstrapResponse · struct · L25-L36 — public record SessionBootstrapResponse( SessionBootstrapUser user, SessionBootstrapPermissions permissions, List<String> portals, AccountLifecycleResponse lifecycle, SessionBootstrapScope currentScope, List<SessionBootstrapUnit> manageableUnits, List<SessionBootstrapClass> manageableClasses, String tenantId, List<String> workspaces )
- SessionBootstrapUser · struct · L38-L44 — public record SessionBootstrapUser( String id, String name, String email, String avatarUrl )
- SessionBootstrapPermissions · struct · L46-L52 — public record SessionBootstrapPermissions( boolean canAccessGlobalErg, List<String> roles, List<String> grantedPermissions, List<String> deniedPermissions )
- SessionBootstrapScope · struct · L54-L59 — public record SessionBootstrapScope( String level, String unitId, String classId )
- SessionBootstrapUnit · struct · L61-L68 — public record SessionBootstrapUnit( String id, String name, String avatar, String type, String level )
- SessionBootstrapClass · struct · L70-L78 — public record SessionBootstrapClass( String id, String name, String unitId, String grade, String academicYear, String status )
