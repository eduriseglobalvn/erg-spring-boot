# src/main/java/com/erg/ergspringboot/platform/cache/ErgTieredCacheManager.java

- ErgTieredCacheManager · class · L10-L113 — public final class ErgTieredCacheManager implements CacheManager
- ErgTieredCacheManager · method · L15-L27 — public ErgTieredCacheManager( CacheDescriptorRegistry descriptors, CacheKeyFactory keys, CacheValueCodec codec, RedisCacheStore store, CacheTenantResolver tenants, CacheGenerationService generations, CacheFailurePolicy failures, CacheLoadCoordinator loads )
- ErgTieredCacheManager · method · L29-L41 — public ErgTieredCacheManager( CacheDescriptorRegistry descriptors, CacheKeyFactory keys, CacheValueCodec codec, RedisCacheStore store, CacheTenantResolver tenants, CacheGenerationService generations, CacheFailurePolicy failures, CacheLoadCoordinator loads, Set<String> l2Names )
- ErgTieredCacheManager · method · L43-L56 — public ErgTieredCacheManager( CacheDescriptorRegistry descriptors, CacheKeyFactory keys, CacheValueCodec codec, RedisCacheStore store, CacheTenantResolver tenants, CacheGenerationService generations, CacheFailurePolicy failures, CacheLoadCoordinator loads, Set<String> l2Names, CacheInvalidationService invalidations )
- ErgTieredCacheManager · method · L58-L88 — public ErgTieredCacheManager( CacheDescriptorRegistry descriptors, CacheKeyFactory keys, CacheValueCodec codec, RedisCacheStore store, CacheTenantResolver tenants, CacheGenerationService generations, CacheFailurePolicy failures, CacheLoadCoordinator loads, Set<String> l2Names, CacheInvalidationService invalidations, CacheMetrics metrics )
- getCache · method · L90-L93 — @Override public Cache getCache(String name)
- getCacheNames · method · L95-L98 — @Override public Collection<String> getCacheNames()
- descriptor · method · L100-L102 — public CacheDescriptor<?> descriptor(String cacheName)
- clearLocal · method · L104-L112 — public void clearLocal(String cacheName, String tenantId)
