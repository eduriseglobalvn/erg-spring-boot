# src/main/java/com/erg/ergspringboot/platform/cache/CacheDescriptor.java

- CacheDescriptor · struct · L9-L55 — public record CacheDescriptor<T>( String name, JavaType valueType, Duration l1Ttl, Duration l2Ttl, long l1MaximumWeightBytes, int maximumSerializedBytes, boolean tenantRequired, boolean cacheNulls, /** Optional: the scope (teacher, assignment, student...) a key belongs to, so writes can invalidate one scope. */ Function<Object, String> scopeOf )
- CacheDescriptor · method · L38-L41 — public CacheDescriptor(String name, JavaType valueType, Duration l1Ttl, Duration l2Ttl, long l1MaximumWeightBytes, int maximumSerializedBytes, boolean tenantRequired, boolean cacheNulls)
- scopeFor · method · L44-L48 — public String scopeFor(Object sourceKey)
- requirePositive · method · L50-L54 — private static void requirePositive(Duration value, String name)
