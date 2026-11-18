# src/main/java/com/erg/ergspringboot/platform/graphql/GraphQlRateLimiter.java

- GraphQlRateLimiter · class · L27-L135 — @Component public class GraphQlRateLimiter
- GraphQlRateLimiter · method · L36-L38 — public GraphQlRateLimiter(ErgGraphQlProperties properties)
- GraphQlRateLimiter · method · L40-L49 — @Autowired public GraphQlRateLimiter( ErgGraphQlProperties properties, ObjectProvider<GraphQlRateLimitCounterRouter> redisCounterProvider, LocalEmergencyRateLimitCounter localCounter )
- allow · method · L51-L67 — public Decision allow(GraphQlRateLimitKey key)
- allowWithRedis · method · L69-L94 — private Decision allowWithRedis( GraphQlRateLimitKey key, int limit, long windowStart, ErgGraphQlProperties.RateLimit config )
- allowLocal · method · L96-L104 — private Decision allowLocal(GraphQlRateLimitKey key, int limit, long windowStart, long retryAfterMillis)
- redisKey · method · L106-L108 — private String redisKey(GraphQlRateLimitKey key, long windowStart)
- digest · method · L110-L119 — private String digest(GraphQlRateLimitKey key)
- safe · method · L121-L123 — private String safe(String value)
- Decision · struct · L125-L133 — public record Decision(boolean allowed, long retryAfterSeconds)
- allow · method · L126-L128 — static Decision allow()
- reject · method · L130-L132 — static Decision reject(long retryAfterSeconds)
