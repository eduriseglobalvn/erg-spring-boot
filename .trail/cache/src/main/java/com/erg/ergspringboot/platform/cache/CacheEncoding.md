# src/main/java/com/erg/ergspringboot/platform/cache/CacheEncoding.java

- CacheEncoding · struct · L3-L20 — public record CacheEncoding(byte[] bytes, int serializedSize, boolean cacheable)
- bytes · method · L8-L11 — @Override public byte[] bytes()
- accepted · method · L13-L15 — public static CacheEncoding accepted(byte[] bytes)
- oversized · method · L17-L19 — public static CacheEncoding oversized(int serializedSize)
