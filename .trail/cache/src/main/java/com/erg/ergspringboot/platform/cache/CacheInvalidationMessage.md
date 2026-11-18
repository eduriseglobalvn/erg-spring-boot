# src/main/java/com/erg/ergspringboot/platform/cache/CacheInvalidationMessage.java

- CacheInvalidationMessage · struct · L6-L24 — public record CacheInvalidationMessage( int schemaVersion, String eventId, String sourceInstanceId, String tenantId, String cacheName, long generation, Instant occurredAt )
- generation · method · L15-L23 — public static CacheInvalidationMessage generation( String sourceInstanceId, String tenantId, String cacheName, long generation )
