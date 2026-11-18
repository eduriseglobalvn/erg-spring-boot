# src/main/java/com/erg/ergspringboot/platform/graphql/ratelimit/Redis88IncrexRateLimitCounter.java

- Redis88IncrexRateLimitCounter · class · L11-L49 — public final class Redis88IncrexRateLimitCounter implements GraphQlRateLimitCounter
- Redis88IncrexRateLimitCounter · method · L15-L17 — public Redis88IncrexRateLimitCounter(StringRedisTemplate redis)
- increment · method · L19-L44 — @Override public RateLimitCounterResult increment(String key, long upperBound, Instant windowEnd)
- bytes · method · L46-L48 — private static byte[] bytes(String value)
