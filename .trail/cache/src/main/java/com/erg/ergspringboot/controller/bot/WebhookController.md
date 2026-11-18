# src/main/java/com/erg/ergspringboot/controller/bot/WebhookController.java

- WebhookController · class · L20-L85 — @RestController public class WebhookController
- WebhookController · method · L28-L36 — public WebhookController(DiscordEd25519SignatureVerifier discordVerifier, TelegramSecretTokenVerifier telegramVerifier, WebhookInboxService inbox, WebhookProperties properties, ObjectMapper mapper)
- discord · method · L38-L50 — @PostMapping(path = "/webhooks/discord", consumes = "application/json") public ResponseEntity<ApiResponse<Void>> discord(@RequestBody byte[] rawBody, @RequestHeader("X-Signature-Ed25519") String signature, @RequestHeader("X-Signature-Timestamp") String timestamp, HttpServletRequest request)
- telegram · method · L52-L62 — @PostMapping(path = "/webhooks/telegram", consumes = "application/json") public ResponseEntity<ApiResponse<Void>> telegram(@RequestBody byte[] rawBody, @RequestHeader("X-Telegram-Bot-Api-Secret-Token") String secretToken, HttpServletRequest request)
- enforceBodyLimit · method · L64-L68 — private void enforceBodyLimit(byte[] body)
- read · method · L70-L73 — private <T> T read(byte[] body, Class<T> type)
- readTree · method · L75-L78 — private JsonNode readTree(byte[] body)
- accepted · method · L80-L84 — private ResponseEntity<ApiResponse<Void>> accepted(HttpServletRequest request)
