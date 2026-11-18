# src/main/java/com/erg/ergspringboot/config/LmsCacheDescriptorContributor.java

- LmsCacheDescriptorContributor · class · L25-L64 — @Component public class LmsCacheDescriptorContributor implements CacheDescriptorContributor
- descriptors · method · L27-L47 — @Override public List<CacheDescriptor<?>> descriptors(ObjectMapper mapper)
- descriptor · method · L49-L51 — private CacheDescriptor<Object> descriptor(String name, JavaType type, Duration ttl, long l1MiB)
- descriptor · method · L54-L57 — private CacheDescriptor<Object> descriptor(String name, JavaType type, Duration ttl, long l1MiB, Function<Object, String> scope)
- keyPart · method · L60-L63 — static Function<Object, String> keyPart(int index)
