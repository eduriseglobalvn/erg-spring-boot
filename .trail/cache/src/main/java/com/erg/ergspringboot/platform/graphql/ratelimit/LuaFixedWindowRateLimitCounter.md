# src/main/java/com/erg/ergspringboot/platform/graphql/ratelimit/LuaFixedWindowRateLimitCounter.java

- LuaFixedWindowRateLimitCounter · class · L8-L42 — public final class LuaFixedWindowRateLimitCounter implements GraphQlRateLimitCounter
- LuaFixedWindowRateLimitCounter · method · L25-L27 — public LuaFixedWindowRateLimitCounter(StringRedisTemplate redis)
- increment · method · L29-L41 — @Override public RateLimitCounterResult increment(String key, long upperBound, Instant windowEnd)
