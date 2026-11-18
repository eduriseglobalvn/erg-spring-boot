# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationDeviceService.java

- NotificationDeviceService · class · L23-L203 — @Service public class NotificationDeviceService
- NotificationDeviceService · method · L30-L38 — public NotificationDeviceService( NotificationDeviceRegistrationRepository deviceRepository, NotificationTopicMembershipRepository topicMembershipRepository, NotificationTokenCipher tokenCipher )
- register · method · L40-L78 — @Transactional public DeviceRegistrationResponse register(String tenantId, String userId, String portal, RegisterDeviceRequest request)
- unregister · method · L80-L95 — @Transactional public void unregister(String tenantId, String userId, String portal, UnregisterDeviceRequest request)
- heartbeat · method · L97-L105 — @Transactional public DeviceRegistrationResponse heartbeat(String tenantId, String userId, String portal, HeartbeatDeviceRequest request)
- revokeOwnDevice · method · L107-L112 — @Transactional public void revokeOwnDevice(String tenantId, String userId, String portal, String id)
- findHeartbeatDevice · method · L114-L138 — private NotificationDeviceRegistrationEntity findHeartbeatDevice( String tenantId, String userId, String portal, HeartbeatDeviceRequest request )
- assertBindableToUser · method · L140-L148 — private void assertBindableToUser(NotificationDeviceRegistrationEntity entity, String userId)
- revoke · method · L150-L155 — private void revoke(NotificationDeviceRegistrationEntity entity)
- syncPortalTopic · method · L157-L169 — private void syncPortalTopic(String tenantId, NotificationDeviceRegistrationEntity device, OffsetDateTime now)
- toResponse · method · L171-L180 — private DeviceRegistrationResponse toResponse(NotificationDeviceRegistrationEntity entity)
- sanitize · method · L182-L184 — private String sanitize(String value)
- firstText · method · L186-L189 — private String firstText(String value, String fallback)
- trimToNull · method · L191-L193 — private String trimToNull(String value)
- sha256 · method · L195-L202 — private String sha256(String value)
