# src/main/java/com/erg/ergspringboot/common/response/auth/AuthResponses.java

- AuthResponses · class · L7-L128 — public final class AuthResponses
- AuthResponses · method · L9-L10 — private AuthResponses()
- AuthResponse · struct · L12-L24 — public record AuthResponse( ProfileResponse user, String accessToken, String refreshToken, long expiresIn, String tokenType, SessionDeviceResponse session, List<String> permissions, List<String> portals, String accountType, String accessLevel )
- TokenResponse · struct · L26-L32 — public record TokenResponse( String accessToken, String refreshToken, long expiresIn, String tokenType )
- SessionDeviceResponse · struct · L34-L48 — public record SessionDeviceResponse( String sessionId, String deviceId, String deviceName, String portal, String ipAddress, String userAgent, boolean current, boolean revoked, String revokedReason, String createdAt, String lastSeenAt, String expiresAt )
- ProfileResponse · struct · L50-L66 — public record ProfileResponse( String id, String email, String fullName, String avatarUrl, String phone, String status, String provider, String accountType, String accessLevel, String lastLoginProvider, List<String> roles, boolean isProfileCompleted, String createdAt, AccountLifecycleResponse lifecycle )
- LoginAttemptResponse · struct · L68-L85 — public record LoginAttemptResponse( String id, String tenantId, String userId, String attemptedEmail, String ipAddress, String countryCode, String countryName, String continentCode, String userAgent, String deviceId, String deviceName, String portal, String result, String reason, String createdAt )
- IpSecurityStatusResponse · struct · L87-L99 — public record IpSecurityStatusResponse( String ip, boolean blocked, boolean allowlisted, String countryCode, String continentCode, boolean geoBlocked, long failedAttemptsIp, Long failedAttemptsEmail, long windowSeconds, int threshold )
- AuthErrorResponse · struct · L101-L102 — public record AuthErrorResponse(String code, String message)
- BffSessionResponse · struct · L105-L118 — public record BffSessionResponse( String userId, String tenantId, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals, List<String> workspaces, String accountType, String accessLevel, Map<String, Object> profile, BffScopeResponse scope )
- BffScopeResponse · struct · L120-L127 — public record BffScopeResponse( List<String> managedEducationUnitIds, List<String> managedClassIds, String currentEducationUnitId, String currentClassId, String fingerprint )
