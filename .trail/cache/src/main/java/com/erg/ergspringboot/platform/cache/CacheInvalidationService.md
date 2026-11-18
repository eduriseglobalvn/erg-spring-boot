# src/main/java/com/erg/ergspringboot/platform/cache/CacheInvalidationService.java

- CacheInvalidationService · class · L9-L85 — public final class CacheInvalidationService
- CacheInvalidationService · method · L17-L22 — public CacheInvalidationService( CacheGenerationService generations, CacheInvalidationPublisher publisher )
- CacheInvalidationService · method · L24-L32 — CacheInvalidationService( CacheGenerationService generations, CacheInvalidationPublisher publisher, String sourceInstanceId )
- clearTenantCache · method · L34-L41 — public void clearTenantCache(String tenantId, String cacheName)
- clearTenantCacheScope · method · L44-L46 — public void clearTenantCacheScope(String tenantId, String cacheName, String scope)
- requests · method · L48-L68 — @SuppressWarnings("unchecked") private Set<Request> requests()
- {anonymous} · class · L54-L66 — new TransactionSynchronization()
- afterCommit · method · L55-L58 — @Override public void afterCommit()
- afterCompletion · method · L60-L65 — @Override public void afterCompletion(int status)
- apply · method · L70-L76 — private void apply(Request request)
- require · method · L78-L81 — private String require(String value, String name)
- Request · struct · L83-L84 — private record Request(String tenantId, String cacheName)
