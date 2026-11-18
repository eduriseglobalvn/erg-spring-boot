# src/main/java/com/erg/ergspringboot/learningstandards/internal/security/RsaLtiLaunchTokenVerifier.java

- RsaLtiLaunchTokenVerifier · class · L22-L139 — @Component public final class RsaLtiLaunchTokenVerifier implements LtiLaunchTokenVerifier
- RsaLtiLaunchTokenVerifier · method · L27-L29 — public RsaLtiLaunchTokenVerifier(ObjectMapper objectMapper)
- validateRegistration · method · L31-L42 — @Override public void validateRegistration(Registration registration)
- verify · method · L44-L81 — @Override public VerifiedLaunch verify(String signedToken, String nonce, Registration registration)
- publicKey · method · L83-L93 — private PublicKey publicKey(String pem)
- audienceContains · method · L95-L102 — private boolean audienceContains(JsonNode node, String expected)
- text · method · L104-L107 — private String text(JsonNode node, String field)
- longValue · method · L109-L112 — private long longValue(JsonNode node)
- allowedTarget · method · L114-L124 — private boolean allowedTarget(String target, String allowedHost)
- https · method · L126-L134 — private boolean https(String value)
- blank · method · L136-L138 — private boolean blank(String value)
