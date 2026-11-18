# src/test/java/com/erg/ergspringboot/notifications/internal/NotificationCommandServiceTest.java

- NotificationCommandServiceTest · class · L32-L191 — @ExtendWith(MockitoExtension.class) class NotificationCommandServiceTest
- enqueueRejectsTopicOutsideTenantNamespace · method · L53-L62 — @Test void enqueueRejectsTopicOutsideTenantNamespace()
- enqueueRejectsReservedDataKeys · method · L64-L73 — @Test void enqueueRejectsReservedDataKeys()
- enqueueCreatesTenantScopedTopicOutbox · method · L75-L105 — @Test void enqueueCreatesTenantScopedTopicOutbox()
- service · method · L107-L118 — private NotificationCommandService service()
- enqueueHonoursPerEventTypeInboxAndPushOptOuts · method · L120-L149 — @Test void enqueueHonoursPerEventTypeInboxAndPushOptOuts()
- preference · method · L151-L160 — private NotificationPreferenceEntity preference(String userId, boolean inbox, boolean push)
- device · method · L162-L171 — private NotificationDeviceRegistrationEntity device(String id, String userId)
- command · method · L173-L190 — private NotificationCommand command(List<String> userIds, String topicName, Map<String, String> data)
