# src/main/java/com/erg/ergspringboot/platform/graphql/ratelimit/RateLimitCounterConfiguration.java

- RateLimitCounterConfiguration · class · L9-L42 — @Configuration(proxyBeanMethods = false) @ConditionalOnProperty(prefix = "erg.redis.state", name = "enabled", havingValue = "true") public class RateLimitCounterConfiguration
- redisCapabilityDetector · method · L13-L18 — @Bean RedisCapabilityDetector redisCapabilityDetector( @Qualifier("stateStringRedisTemplate") StringRedisTemplate redis )
- redis88IncrexRateLimitCounter · method · L20-L25 — @Bean Redis88IncrexRateLimitCounter redis88IncrexRateLimitCounter( @Qualifier("stateStringRedisTemplate") StringRedisTemplate redis )
- luaFixedWindowRateLimitCounter · method · L27-L32 — @Bean LuaFixedWindowRateLimitCounter luaFixedWindowRateLimitCounter( @Qualifier("stateStringRedisTemplate") StringRedisTemplate redis )
- graphQlRateLimitCounterRouter · method · L34-L41 — @Bean GraphQlRateLimitCounterRouter graphQlRateLimitCounterRouter( RedisCapabilityDetector capabilities, Redis88IncrexRateLimitCounter increx, LuaFixedWindowRateLimitCounter lua )
