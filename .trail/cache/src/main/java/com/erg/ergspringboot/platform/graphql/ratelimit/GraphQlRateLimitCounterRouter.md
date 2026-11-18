# src/main/java/com/erg/ergspringboot/platform/graphql/ratelimit/GraphQlRateLimitCounterRouter.java

- GraphQlRateLimitCounterRouter · class · L5-L27 — public final class GraphQlRateLimitCounterRouter implements GraphQlRateLimitCounter
- GraphQlRateLimitCounterRouter · method · L11-L19 — public GraphQlRateLimitCounterRouter( RedisCapabilityDetector capabilities, Redis88IncrexRateLimitCounter increx, LuaFixedWindowRateLimitCounter lua )
- increment · method · L21-L26 — @Override public RateLimitCounterResult increment(String key, long upperBound, Instant windowEnd)
