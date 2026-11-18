# src/main/java/com/erg/ergspringboot/users/internal/employee/EmployeeSecurityActivityService.java

- EmployeeSecurityActivityService · class · L33-L268 — @Service public class EmployeeSecurityActivityService
- EmployeeSecurityActivityService · method · L48-L60 — public EmployeeSecurityActivityService( SecurityEventRepository securityEventRepository, UserRepository userRepository, AuthLoginAttemptRepository loginAttemptRepository, UserActivityRepository activityRepository, AuthSessionRepository sessionRepository )
- listUnifiedFeed · method · L62-L138 — @Transactional(readOnly = true) public SecurityFeedPageResponse listUnifiedFeed( String tenantId, String userId, String sourceType, Integer page, Integer limit )
- listSecurityEvents · method · L140-L160 — @Transactional(readOnly = true) public SecurityEventPageResponse listSecurityEvents( String userId, String tenantId, Integer page, Integer limit )
- toResponse · method · L162-L169 — private SecurityEventResponse toResponse(SecurityEvent event)
- fromSecurityEvent · method · L171-L177 — private RawFeedItem fromSecurityEvent(SecurityEvent event)
- fromLoginAttempt · method · L179-L190 — private RawFeedItem fromLoginAttempt(AuthLoginAttempt attempt)
- fromUserActivity · method · L192-L199 — private RawFeedItem fromUserActivity(UserActivity activity)
- fromSession · method · L201-L215 — private RawFeedItem fromSession(AuthSession session)
- toResponse · method · L217-L224 — private SecurityFeedItemResponse toResponse(RawFeedItem item, User user)
- platform · method · L226-L231 — private String platform(String userAgent)
- normalizeTenant · method · L233-L235 — private String normalizeTenant(String tenantId)
- rejectDeepPage · method · L237-L243 — private void rejectDeepPage(int requestedRows)
- trimToNull · method · L245-L247 — private String trimToNull(String value)
- RawFeedItem · struct · L249-L267 — private record RawFeedItem( String id, String sourceType, String eventType, String tenantId, String userId, String severity, String portal, String platform, String result, String riskCode, String sessionId, String deviceId, String ipAddress, String reason, Map<String, Object> metadata, OffsetDateTime occurredAt )
