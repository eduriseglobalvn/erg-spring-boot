# src/main/java/com/erg/ergspringboot/notifications/push/ServiceAccountAccessTokenProvider.java

- ServiceAccountAccessTokenProvider · class · L23-L144 — public class ServiceAccountAccessTokenProvider implements AccessTokenProvider
- ServiceAccountAccessTokenProvider · method · L34-L38 — public ServiceAccountAccessTokenProvider(String serviceAccountPath, HttpClient httpClient, ObjectMapper objectMapper)
- accessToken · method · L40-L56 — @Override public Optional<String> accessToken()
- refreshToken · method · L58-L86 — private CachedToken refreshToken() throws IOException, InterruptedException, GeneralSecurityException
- signJwt · method · L88-L105 — private String signJwt(String clientEmail, String privateKeyPem, String audience, Instant now) throws GeneralSecurityException
- privateKey · method · L107-L114 — private PrivateKey privateKey(String privateKeyPem) throws GeneralSecurityException
- text · method · L116-L119 — private String text(JsonNode node, String field)
- longValue · method · L121-L124 — private long longValue(JsonNode node, String field, long fallback)
- firstText · method · L126-L128 — private String firstText(String value, String fallback)
- encode · method · L130-L132 — private String encode(String value)
- base64Url · method · L134-L136 — private String base64Url(byte[] value)
- json · method · L138-L140 — private String json(String value)
- CachedToken · struct · L142-L143 — private record CachedToken(String value, Instant expiresAt)
