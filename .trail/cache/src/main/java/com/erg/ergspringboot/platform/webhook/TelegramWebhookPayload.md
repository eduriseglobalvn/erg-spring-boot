# src/main/java/com/erg/ergspringboot/platform/webhook/TelegramWebhookPayload.java

- TelegramWebhookPayload · struct · L7-L9 — @JsonIgnoreProperties(ignoreUnknown = true) public record TelegramWebhookPayload(@JsonProperty("update_id") long updateId, JsonNode message, @JsonProperty("callback_query") JsonNode callbackQuery)
