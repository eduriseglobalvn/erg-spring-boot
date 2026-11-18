# src/main/java/com/erg/ergspringboot/notifications/NotificationOperations.java

- NotificationOperations · class · L16-L42 — @Service public class NotificationOperations
- NotificationOperations · method · L21-L24 — public NotificationOperations(NotificationService notifications, NotificationDeviceService devices)
- listInbox · method · L26-L28 — public PageResponse<NotificationItemResponse> listInbox(String tenant, String user, String portal, String status, int page, int size)
- unreadCount · method · L29-L29 — public UnreadCountResponse unreadCount(String tenant, String user, String portal)
- detail · method · L30-L30 — public NotificationItemResponse detail(String tenant, String user, String portal, String id)
- markAllRead · method · L31-L31 — public MarkReadResponse markAllRead(String tenant, String user, String portal)
- markRead · method · L32-L32 — public MarkReadResponse markRead(String tenant, String user, String portal, String id)
- archive · method · L33-L33 — public ArchiveResponse archive(String tenant, String user, String portal, String id)
- preferences · method · L34-L34 — public List<NotificationPreferenceResponse> preferences(String tenant, String user, String portal)
- updatePreferences · method · L35-L37 — public List<NotificationPreferenceResponse> updatePreferences(String tenant, String user, String portal, List<PreferenceUpdateItemRequest> preferences)
- registerDevice · method · L38-L38 — public DeviceRegistrationResponse registerDevice(String tenant, String user, String portal, RegisterDeviceRequest body)
- unregisterDevice · method · L39-L39 — public void unregisterDevice(String tenant, String user, String portal, UnregisterDeviceRequest body)
- heartbeat · method · L40-L40 — public DeviceRegistrationResponse heartbeat(String tenant, String user, String portal, HeartbeatDeviceRequest body)
- revokeDevice · method · L41-L41 — public void revokeDevice(String tenant, String user, String portal, String deviceId)
