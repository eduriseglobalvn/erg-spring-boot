# src/main/java/com/erg/ergspringboot/platform/web/LegacyApiRegistry.java

- LegacyApiRegistry · class · L9-L49 — @Component public class LegacyApiRegistry
- LegacyApiRegistry · method · L15-L17 — public LegacyApiRegistry()
- LegacyApiRegistry · method · L19-L28 — LegacyApiRegistry(LocalDate today)
- find · method · L30-L32 — public Optional<LegacyRoute> find(String requestPath)
- LegacyRoute · struct · L34-L48 — public record LegacyRoute( String pattern, String routeGroup, String owner, LocalDate sunset, String legacyPrefix, String canonicalPrefix )
- successor · method · L42-L47 — public String successor(String requestPath)
