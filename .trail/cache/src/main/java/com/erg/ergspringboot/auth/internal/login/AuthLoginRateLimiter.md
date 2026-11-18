# src/main/java/com/erg/ergspringboot/auth/internal/login/AuthLoginRateLimiter.java

- AuthLoginRateLimiter · class · L19-L141 — @Component public class AuthLoginRateLimiter
- AuthLoginRateLimiter · method · L31-L40 — @Autowired public AuthLoginRateLimiter( ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter, ErgAuthProperties properties)
- AuthLoginRateLimiter · method · L43-L50 — public AuthLoginRateLimiter( ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter, boolean enabled, int sourceLimit, int accountLimit, int deviceLimit)
- AuthLoginRateLimiter · method · L52-L60 — private AuthLoginRateLimiter(ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter, boolean enabled, int sourceLimit, int accountLimit, int deviceLimit, boolean captureDebugKeys)
- localForTest · method · L62-L64 — static AuthLoginRateLimiter localForTest(int sourceLimit, int accountLimit, int deviceLimit)
- withCounterForTest · method · L66-L69 — static AuthLoginRateLimiter withCounterForTest(ObjectProvider<GraphQlRateLimitCounterRouter> provider, int sourceLimit, int accountLimit, int deviceLimit)
- allow · method · L72-L76 — public Decision allow(String identifier, AuthClientContext context)
- allowRequest · method · L79-L85 — public Decision allowRequest(AuthClientContext context)
- allowAccount · method · L91-L94 — public Decision allowAccount(String accountKey)
- check · method · L96-L106 — private Decision check(java.util.function.LongPredicate counters)
- windowEnd · method · L108-L110 — private static Instant windowEnd(long windowStart)
- debugKeys · method · L112-L112 — Set<String> debugKeys()
- increment · method · L114-L121 — private boolean increment(String key, long limit, Instant windowEnd)
- key · method · L123-L125 — private String key(String dimension, String value, long windowStart)
- digest · method · L127-L134 — private String digest(String value)
- first · method · L136-L138 — private String first(String first, String fallback)
- Decision · struct · L140-L140 — public record Decision(boolean allowed, long retryAfterSeconds)
