# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationService.java

- NotificationService · class · L27-L199 — @Service public class NotificationService
- NotificationService · method · L33-L39 — public NotificationService( NotificationRecipientRepository recipientRepository, NotificationPreferenceRepository preferenceRepository )
- listInbox · method · L41-L59 — @Transactional(readOnly = true) public PageResponse<NotificationItemResponse> listInbox( String tenantId, String userId, String portal, String status, int pageNumber, int pageSize )
- detail · method · L61-L66 — @Transactional(readOnly = true) public NotificationItemResponse detail(String tenantId, String userId, String portal, String id)
- unreadCount · method · L68-L78 — @Transactional(readOnly = true) public UnreadCountResponse unreadCount(String tenantId, String userId, String portal)
- markRead · method · L80-L90 — @Transactional public MarkReadResponse markRead(String tenantId, String userId, String portal, String id)
- markAllRead · method · L92-L96 — @Transactional public MarkReadResponse markAllRead(String tenantId, String userId, String portal)
- archive · method · L98-L104 — @Transactional public ArchiveResponse archive(String tenantId, String userId, String portal, String id)
- preferences · method · L106-L112 — @Transactional(readOnly = true) public List<NotificationPreferenceResponse> preferences(String tenantId, String userId, String portal)
- updatePreferences · method · L114-L151 — @Transactional public List<NotificationPreferenceResponse> updatePreferences( String tenantId, String userId, String portal, List<PreferenceUpdateItemRequest> updates )
- ownRecipient · method · L153-L157 — private NotificationRecipientEntity ownRecipient(String tenantId, String userId, String portal, String id)
- toItem · method · L159-L176 — private NotificationItemResponse toItem(NotificationInboxProjection projection)
- toPreference · method · L178-L186 — private NotificationPreferenceResponse toPreference(NotificationPreferenceEntity entity)
- normalizedStatus · method · L188-L194 — private String normalizedStatus(String status)
- clamp · method · L196-L198 — private int clamp(int value, int min, int max)
