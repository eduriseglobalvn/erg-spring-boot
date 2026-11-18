# src/main/java/com/erg/ergspringboot/platform/cache/RedisTemplateCacheStore.java

- RedisTemplateCacheStore · class · L6-L28 — public final class RedisTemplateCacheStore implements RedisCacheStore
- RedisTemplateCacheStore · method · L10-L12 — public RedisTemplateCacheStore(RedisTemplate<String, byte[]> redis)
- get · method · L14-L17 — @Override public byte[] get(String key)
- put · method · L19-L22 — @Override public void put(String key, byte[] value, Duration ttl)
- evict · method · L24-L27 — @Override public void evict(String key)
