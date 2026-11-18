# src/main/java/com/erg/ergspringboot/lms/LmsReadCacheInvalidator.java

- LmsReadCacheInvalidator · class · L25-L128 — @Component public class LmsReadCacheInvalidator
- LmsReadCacheInvalidator · method · L36-L39 — @org.springframework.beans.factory.annotation.Autowired public LmsReadCacheInvalidator(CacheManager caches, ObjectProvider<CacheInvalidationService> invalidations)
- LmsReadCacheInvalidator · method · L41-L44 — public LmsReadCacheInvalidator(CacheManager caches, CacheInvalidationService invalidations)
- evictAfterCommit · method · L46-L65 — public void evictAfterCommit(String tenantId, Collection<String> cacheNames)
- {anonymous} · class · L59-L64 — new TransactionSynchronization()
- afterCommit · method · L60-L63 — @Override public void afterCommit()
- evictAttemptAfterCommit · method · L72-L83 — public void evictAttemptAfterCommit(String tenantId, Attempt attempt, Assignment assignment, String studentUserId)
- evictScopesAfterCommit · method · L85-L98 — void evictScopesAfterCommit(String tenantId, Map<String, List<String>> scopesByCache)
- ids · method · L100-L102 — private static List<String> ids(String... values)
- afterCommit · method · L104-L115 — private static void afterCommit(Runnable action)
- {anonymous} · class · L109-L114 — new TransactionSynchronization()
- afterCommit · method · L110-L113 — @Override public void afterCommit()
- clearLocal · method · L117-L127 — private void clearLocal(String tenant, String name)
