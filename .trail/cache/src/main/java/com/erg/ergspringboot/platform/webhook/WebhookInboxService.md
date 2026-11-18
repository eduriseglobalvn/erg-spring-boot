# src/main/java/com/erg/ergspringboot/platform/webhook/WebhookInboxService.java

- WebhookInboxService · class · L13-L60 — @Service public class WebhookInboxService
- WebhookInboxService · method · L21-L28 — public WebhookInboxService(WebhookReplayGuard replayGuard, JdbcTemplate jdbc, ObjectMapper mapper, WebhookProperties properties, ObjectProvider<MeterRegistry> metrics)
- accept · method · L30-L41 — @Transactional("postgresTransactionManager") public void accept(String provider, String receiptKey, JsonNode payload)
- rejected · method · L44-L47 — public void rejected(String provider, String reason)
- json · method · L52-L55 — private String json(JsonNode payload)
- counter · method · L57-L59 — private void counter(String name, String provider)
