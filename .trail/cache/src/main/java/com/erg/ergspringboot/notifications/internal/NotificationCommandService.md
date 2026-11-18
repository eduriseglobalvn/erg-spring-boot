# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationCommandService.java

- NotificationCommandService · class · L25-L291 — @Service public class NotificationCommandService
- NotificationCommandService · method · L48-L66 — public NotificationCommandService( NotificationMessageRepository messageRepository, NotificationRecipientRepository recipientRepository, NotificationDeviceRegistrationRepository deviceRepository, NotificationOutboxRepository outboxRepository, NotificationPushProperties properties, NotificationTokenCipher tokenCipher, NotificationMetrics metrics, NotificationPreferenceRepository preferenceRepository )
- enqueue · method · L68-L160 — @Transactional public NotificationCommandResult enqueue(NotificationCommand command)
- validateTargets · method · L162-L166 — private void validateTargets(Set<String> userIds, String topicName)
- validatePayloadData · method · L168-L180 — private void validatePayloadData(Map<String, String> data)
- normalizedUserIds · method · L182-L194 — private Set<String> normalizedUserIds(List<String> userIds)
- normalizedTopicName · method · L196-L211 — private String normalizedTopicName(String tenantId, String topicName)
- outboxForDevice · method · L213-L227 — private NotificationOutboxEntity outboxForDevice( NotificationMessageEntity message, NotificationCommand command, NotificationDeviceRegistrationEntity device )
- outboxForTopic · method · L229-L231 — private NotificationOutboxEntity outboxForTopic(NotificationMessageEntity message, NotificationCommand command, String topicName)
- outbox · method · L233-L251 — private NotificationOutboxEntity outbox( NotificationMessageEntity message, String targetKind, String targetRef, Map<String, String> payload )
- payload · method · L253-L271 — private Map<String, String> payload( NotificationMessageEntity message, NotificationCommand command, Map<String, String> extra )
- putIfPresent · method · L273-L277 — private void putIfPresent(Map<String, String> data, String key, String value)
- firstText · method · L279-L282 — private String firstText(String value, String fallback)
- trimToNull · method · L284-L286 — private String trimToNull(String value)
- sanitize · method · L288-L290 — private String sanitize(String value)
