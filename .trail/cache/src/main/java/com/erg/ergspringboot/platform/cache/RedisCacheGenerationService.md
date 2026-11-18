# src/main/java/com/erg/ergspringboot/platform/cache/RedisCacheGenerationService.java

- RedisCacheGenerationService · class · L11-L66 — public final class RedisCacheGenerationService implements CacheGenerationService
- RedisCacheGenerationService · method · L17-L19 — public RedisCacheGenerationService(StringRedisTemplate redis)
- current · method · L21-L34 — @Override public long current(String tenantId, String cacheName)
- increment · method · L36-L48 — @Override public long increment(String tenantId, String cacheName)
- acceptRemote · method · L50-L52 — public void acceptRemote(String tenantId, String cacheName, long generation)
- key · method · L54-L56 — private String key(String tenantId, String cacheName)
- hash · method · L58-L65 — private String hash(String value)
