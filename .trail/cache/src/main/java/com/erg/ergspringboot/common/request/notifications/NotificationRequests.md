# src/main/java/com/erg/ergspringboot/common/request/notifications/NotificationRequests.java

- NotificationRequests · class · L8-L81 — public final class NotificationRequests
- NotificationRequests · method · L10-L11 — private NotificationRequests()
- DeviceClientRequest · struct · L13-L19 — public record DeviceClientRequest( String browserName, String browserVersion, String osName, String userAgent )
- RegisterDeviceRequest · struct · L21-L33 — public record RegisterDeviceRequest( @NotBlank String portal, @NotBlank String platform, String firebaseInstallationId, String registrationToken, String endpoint, String serviceWorkerScope, String permissionState, String locale, String timezone, DeviceClientRequest client )
- UnregisterDeviceRequest · struct · L35-L40 — public record UnregisterDeviceRequest( String portal, String firebaseInstallationId, String registrationToken )
- HeartbeatDeviceRequest · struct · L42-L49 — public record HeartbeatDeviceRequest( String portal, String deviceRegistrationId, String firebaseInstallationId, String registrationToken, String permissionState )
- PreferenceUpdateItemRequest · struct · L51-L58 — public record PreferenceUpdateItemRequest( @NotBlank String eventType, Boolean pushEnabled, Boolean inboxEnabled, Boolean emailEnabled, Map<String, String> quietHours )
- UpdatePreferencesRequest · struct · L60-L64 — public record UpdatePreferencesRequest( @NotBlank String portal, List<PreferenceUpdateItemRequest> preferences )
- AdminSendRequest · struct · L66-L80 — public record AdminSendRequest( String idempotencyKey, @NotBlank String eventType, String sourceType, String sourceId, @NotBlank @Size(max = 180) String title, @NotBlank @Size(max = 500) String bodyPreview, String actionUrl, String priority, String portal, List<String> userIds, String topicName, Map<String, String> data )
