# src/main/java/com/erg/ergspringboot/notifications/NotificationTokenCipher.java

- NotificationTokenCipher · class · L20-L116 — @Component public class NotificationTokenCipher
- NotificationTokenCipher · method · L31-L37 — public NotificationTokenCipher(NotificationPushProperties properties)
- encrypt · method · L39-L59 — public String encrypt(String token)
- decrypt · method · L61-L87 — public String decrypt(String storedToken)
- key · method · L89-L103 — private SecretKeySpec key(String configuredKey)
- decodeKey · method · L105-L111 — private byte[] decodeKey(String configuredKey)
- trimToNull · method · L113-L115 — private String trimToNull(String value)
