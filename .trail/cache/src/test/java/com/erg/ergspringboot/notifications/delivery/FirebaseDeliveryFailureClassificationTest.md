# src/test/java/com/erg/ergspringboot/notifications/delivery/FirebaseDeliveryFailureClassificationTest.java

- FirebaseDeliveryFailureClassificationTest · class · L16-L78 — class FirebaseDeliveryFailureClassificationTest
- fidOnlyTargetIsReportedAsInvalidSoTheDeviceGetsDisabled · method · L18-L27 — @Test void fidOnlyTargetIsReportedAsInvalidSoTheDeviceGetsDisabled()
- transientSenderRuntimeErrorStaysRetryable · method · L29-L37 — @Test void transientSenderRuntimeErrorStaysRetryable()
- decryptFailureIsPermanentAndDoesNotLeakTheCause · method · L39-L51 — @Test void decryptFailureIsPermanentAndDoesNotLeakTheCause()
- adapter · method · L53-L55 — private FirebaseNotificationDeliveryAdapter adapter(FirebasePushSender sender)
- request · method · L57-L60 — private NotificationDeliveryRequest request(String targetKind, String targetRef)
- ThrowingSender · class · L62-L77 — private static final class ThrowingSender implements FirebasePushSender
- sendToRegistrationToken · method · L63-L66 — @Override public SendResult sendToRegistrationToken(FirebasePushPayload payload, String token)
- sendToFid · method · L68-L71 — @Override public SendResult sendToFid(FirebasePushPayload payload, String fid)
- sendToTopic · method · L73-L76 — @Override public SendResult sendToTopic(FirebasePushPayload payload, String topic)
