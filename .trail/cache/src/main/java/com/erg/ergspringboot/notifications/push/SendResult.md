# src/main/java/com/erg/ergspringboot/notifications/push/SendResult.java

- SendResult · struct · L5-L32 — public record SendResult( boolean success, boolean retryable, boolean invalidTarget, int httpStatus, String providerMessageId, String errorCode, String errorMessage, Duration retryAfter, long durationMs )
- success · method · L17-L19 — public static SendResult success(int httpStatus, String providerMessageId, long durationMs)
- failure · method · L21-L31 — public static SendResult failure( boolean retryable, boolean invalidTarget, int httpStatus, String errorCode, String errorMessage, Duration retryAfter, long durationMs )
