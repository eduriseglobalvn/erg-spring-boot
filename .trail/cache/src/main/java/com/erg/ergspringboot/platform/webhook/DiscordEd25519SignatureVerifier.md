# src/main/java/com/erg/ergspringboot/platform/webhook/DiscordEd25519SignatureVerifier.java

- DiscordEd25519SignatureVerifier · class · L11-L58 — @Component public class DiscordEd25519SignatureVerifier implements WebhookSignatureVerifier
- DiscordEd25519SignatureVerifier · method · L17-L20 — @org.springframework.beans.factory.annotation.Autowired public DiscordEd25519SignatureVerifier(WebhookProperties properties)
- DiscordEd25519SignatureVerifier · method · L22-L25 — DiscordEd25519SignatureVerifier(WebhookProperties properties, Clock clock)
- verify · method · L27-L55 — @Override public void verify(byte[] rawBody, String signatureHeader, String timestampHeader)
- blank · method · L57-L57 — private boolean blank(String value)
