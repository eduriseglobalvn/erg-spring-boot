# src/main/java/com/erg/ergspringboot/notifications/push/FirebaseHttpV1PushSender.java

- FirebaseHttpV1PushSender · class · L18-L230 — public class FirebaseHttpV1PushSender implements FirebasePushSender
- FirebaseHttpV1PushSender · method · L25-L35 — public FirebaseHttpV1PushSender( NotificationPushProperties properties, HttpClient httpClient, AccessTokenProvider accessTokenProvider, ObjectMapper objectMapper )
- sendToRegistrationToken · method · L37-L40 — @Override public SendResult sendToRegistrationToken(FirebasePushPayload payload, String registrationToken)
- sendToFid · method · L42-L55 — @Override public SendResult sendToFid(FirebasePushPayload payload, String firebaseInstallationId)
- sendToTopic · method · L57-L60 — @Override public SendResult sendToTopic(FirebasePushPayload payload, String topicName)
- send · method · L62-L112 — private SendResult send(FirebasePushPayload payload, String targetField, String targetValue)
- requestBody · method · L114-L136 — private Map<String, Object> requestBody(FirebasePushPayload payload, String targetField, String targetValue)
- sendUri · method · L138-L142 — private URI sendUri()
- providerMessageId · method · L144-L152 — private String providerMessageId(String responseBody)
- firebaseErrorCode · method · L154-L170 — private String firebaseErrorCode(String responseBody, String fallback)
- isRetryable · method · L172-L174 — private boolean isRetryable(int statusCode)
- isInvalidTarget · method · L176-L184 — private boolean isInvalidTarget(String errorCode)
- retryAfter · method · L186-L190 — private Duration retryAfter(HttpResponse<String> response)
- parseRetryAfter · method · L192-L198 — private Optional<Duration> parseRetryAfter(String value)
- failure · method · L200-L218 — private SendResult failure( Instant startedAt, boolean retryable, boolean invalidTarget, int httpStatus, String errorCode, String errorMessage, Duration retryAfter )
- sample · method · L220-L225 — private String sample(String value)
- isBlank · method · L227-L229 — private boolean isBlank(String value)
