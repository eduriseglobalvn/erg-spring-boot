# src/main/java/com/erg/ergspringboot/auth/internal/outbox/OutboxPayloadCipher.java

- OutboxPayloadCipher · class · L17-L80 — @Component public class OutboxPayloadCipher
- OutboxPayloadCipher · method · L27-L33 — @Autowired public OutboxPayloadCipher( @Value("${ERG_OUTBOX_ENCRYPTION_KEY:${SECRET_OUTBOX__KEY:}}") String configuredKey, Environment environment )
- OutboxPayloadCipher · method · L35-L43 — public OutboxPayloadCipher(String configuredKey)
- requireProductionKey · method · L45-L52 — private static String requireProductionKey(String configuredKey, Environment environment)
- encrypt · method · L54-L66 — public String encrypt(String value)
- decrypt · method · L68-L79 — public String decrypt(String encoded)
