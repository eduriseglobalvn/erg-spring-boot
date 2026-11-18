# src/main/java/com/erg/ergspringboot/platform/cache/CacheKeyFactory.java

- CacheKeyFactory · class · L18-L103 — public final class CacheKeyFactory
- CacheKeyFactory · method · L22-L24 — public CacheKeyFactory(ObjectMapper mapper)
- businessKey · method · L26-L41 — public String businessKey( String tenantId, CacheDescriptor<?> descriptor, Object sourceKey, long generation )
- serializeCanonical · method · L43-L49 — private byte[] serializeCanonical(Object value)
- canonical · method · L51-L86 — private Object canonical(Object value)
- stableString · method · L88-L90 — private String stableString(Object value)
- shortHash · method · L92-L94 — private String shortHash(String value)
- fullHash · method · L96-L102 — private String fullHash(byte[] value)
