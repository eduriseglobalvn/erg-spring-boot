# src/main/java/com/erg/ergspringboot/platform/cache/JacksonCacheValueCodec.java

- JacksonCacheValueCodec · class · L5-L39 — public final class JacksonCacheValueCodec implements CacheValueCodec
- JacksonCacheValueCodec · method · L9-L11 — public JacksonCacheValueCodec(ObjectMapper mapper)
- encode · method · L13-L28 — @Override public <T> CacheEncoding encode(CacheDescriptor<T> descriptor, T value)
- decode · method · L30-L38 — @Override @SuppressWarnings("unchecked") public <T> T decode(CacheDescriptor<T> descriptor, byte[] bytes)
