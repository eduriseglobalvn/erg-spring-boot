# src/main/java/com/erg/ergspringboot/platform/cache/RedisCacheStoreConfiguration.java

- RedisCacheStoreConfiguration · class · L11-L32 — @Configuration(proxyBeanMethods = false) @ConditionalOnProperty(prefix = "erg.redis.cache", name = "enabled", havingValue = "true") public class RedisCacheStoreConfiguration
- cacheRedisTemplate · method · L15-L26 — @Bean RedisTemplate<String, byte[]> cacheRedisTemplate( @Qualifier("cacheRedisConnectionFactory") RedisConnectionFactory connectionFactory )
- redisCacheStore · method · L28-L31 — @Bean RedisCacheStore redisCacheStore(RedisTemplate<String, byte[]> cacheRedisTemplate)
