# src/main/java/com/erg/ergspringboot/config/CacheConfig.java

- CacheConfig · class · L36-L100 — @Configuration @EnableCaching @EnableConfigurationProperties(ErgCacheProperties.class) @ImportRuntimeHints({CaffeineNativeRuntimeHints.class, BusinessCacheRuntimeHints.class}) public class CacheConfig
- cacheManager · method · L42-L55 — @Bean ErgTieredCacheManager cacheManager( ObjectMapper objectMapper, ErgCacheProperties properties, ObjectProvider<RedisCacheStore> redisStore, CacheGenerationService generations, CacheInvalidationService invalidations, CacheMetrics metrics, ObjectProvider<CacheDescriptorContributor> contributors )
- cacheMetrics · method · L57-L60 — @Bean CacheMetrics cacheMetrics(MeterRegistry registry)
- cacheManager · method · L62-L67 — public CacheManager cacheManager()
- build · method · L69-L90 — private ErgTieredCacheManager build(ObjectMapper mapper, ErgCacheProperties properties, RedisCacheStore store, CacheGenerationService generations, CacheInvalidationService invalidations, CacheMetrics metrics, Collection<? extends CacheDescriptorContributor> contributors)
- descriptors · method · L92-L99 — private List<com.erg.ergspringboot.platform.cache.CacheDescriptor<?>> descriptors( ObjectMapper mapper, Collection<? extends CacheDescriptorContributor> contributors)
