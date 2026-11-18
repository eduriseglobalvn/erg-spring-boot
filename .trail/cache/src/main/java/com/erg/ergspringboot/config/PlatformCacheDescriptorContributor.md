# src/main/java/com/erg/ergspringboot/config/PlatformCacheDescriptorContributor.java

- PlatformCacheDescriptorContributor · class · L18-L45 — @Component public class PlatformCacheDescriptorContributor implements CacheDescriptorContributor
- descriptors · method · L20-L39 — @Override public List<CacheDescriptor<?>> descriptors(ObjectMapper mapper)
- descriptor · method · L41-L44 — private CacheDescriptor<Object> descriptor(String name, JavaType type, Duration ttl, long l1MiB)
