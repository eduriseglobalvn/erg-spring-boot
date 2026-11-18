# src/test/java/com/erg/ergspringboot/notifications/delivery/NotificationDeliveryAdapterRegistryTest.java

- NotificationDeliveryAdapterRegistryTest · class · L13-L89 — class NotificationDeliveryAdapterRegistryTest
- rejectsDuplicateHandlersForOnePersistedKey · method · L18-L26 — @Test void rejectsDuplicateHandlersForOnePersistedKey()
- rejectsPersistedKindsWithoutAHandler · method · L28-L33 — @Test void rejectsPersistedKindsWithoutAHandler()
- returnsFailClosedResultForUnknownRuntimeKey · method · L35-L47 — @Test void returnsFailClosedResultForUnknownRuntimeKey()
- exposesAllFirebasePersistedKindsThroughTheSingleAdapter · method · L49-L74 — @Test void exposesAllFirebasePersistedKindsThroughTheSingleAdapter()
- {anonymous} · class · L52-L67 — new FirebasePushSender()
- sendToRegistrationToken · method · L53-L56 — @Override public SendResult sendToRegistrationToken(FirebasePushPayload payload, String token)
- sendToFid · method · L58-L61 — @Override public SendResult sendToFid(FirebasePushPayload payload, String fid)
- sendToTopic · method · L63-L66 — @Override public SendResult sendToTopic(FirebasePushPayload payload, String topic)
- adapter · method · L76-L88 — private NotificationDeliveryAdapter adapter(NotificationDeliveryKey key)
- {anonymous} · class · L77-L87 — new NotificationDeliveryAdapter()
- keys · method · L78-L81 — @Override public Set<NotificationDeliveryKey> keys()
- deliver · method · L83-L86 — @Override public SendResult deliver(NotificationDeliveryRequest request)
