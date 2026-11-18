# src/main/java/com/erg/ergspringboot/notifications/config/FirebaseNotificationConfiguration.java

- FirebaseNotificationConfiguration · class · L18-L107 — @Configuration @ImportRuntimeHints(FirebaseNotificationRuntimeHints.class) public class FirebaseNotificationConfiguration
- firebaseHttpClient · method · L22-L28 — @Bean @ConditionalOnProperty(prefix = "erg.notifications.push", name = "enabled", havingValue = "true") HttpClient firebaseHttpClient(NotificationPushProperties properties)
- firebaseAccessTokenProvider · method · L30-L49 — @Bean @ConditionalOnProperty(prefix = "erg.notifications.push", name = "enabled", havingValue = "true") AccessTokenProvider firebaseAccessTokenProvider( NotificationPushProperties properties, HttpClient firebaseHttpClient, ObjectMapper objectMapper )
- firebasePushSender · method · L51-L60 — @Bean @ConditionalOnProperty(prefix = "erg.notifications.push", name = "enabled", havingValue = "true") FirebasePushSender firebasePushSender( NotificationPushProperties properties, HttpClient firebaseHttpClient, AccessTokenProvider accessTokenProvider, ObjectMapper objectMapper )
- disabledFirebasePushSender · method · L62-L71 — @Bean @ConditionalOnProperty( prefix = "erg.notifications.push", name = "enabled", havingValue = "false", matchIfMissing = true ) FirebasePushSender disabledFirebasePushSender()
- DisabledFirebasePushSender · class · L73-L92 — private static final class DisabledFirebasePushSender implements FirebasePushSender
- sendToRegistrationToken · method · L74-L77 — @Override public SendResult sendToRegistrationToken(FirebasePushPayload payload, String registrationToken)
- sendToFid · method · L79-L82 — @Override public SendResult sendToFid(FirebasePushPayload payload, String firebaseInstallationId)
- sendToTopic · method · L84-L87 — @Override public SendResult sendToTopic(FirebasePushPayload payload, String topicName)
- disabled · method · L89-L91 — private SendResult disabled()
- firstText · method · L94-L102 — private String firstText(String... values)
- trimToNull · method · L104-L106 — private String trimToNull(String value)
