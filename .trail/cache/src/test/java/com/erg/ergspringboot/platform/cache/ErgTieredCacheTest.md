# src/test/java/com/erg/ergspringboot/platform/cache/ErgTieredCacheTest.java

- ErgTieredCacheTest · class · L15-L147 — class ErgTieredCacheTest
- fillsL2AndL1ThenReloadsL1FromL2 · method · L17-L33 — @Test void fillsL2AndL1ThenReloadsL1FromL2() throws Exception
- cacheStoreFailureFallsBackToLoaderAndKeepsL1Useful · method · L35-L47 — @Test void cacheStoreFailureFallsBackToLoaderAndKeepsL1Useful() throws Exception
- clearInsideTransactionDropsL1EntriesRefilledBeforeCommit · method · L49-L64 — @Test void clearInsideTransactionDropsL1EntriesRefilledBeforeCommit()
- clearingOneScopeKeepsOtherScopesInL1AndL2 · method · L66-L83 — @Test void clearingOneScopeKeepsOtherScopesInL1AndL2()
- tenantWideClearStillInvalidatesScopedKeys · method · L85-L95 — @Test void tenantWideClearStillInvalidatesScopedKeys()
- Fixture · class · L97-L122 — private static final class Fixture
- Fixture · method · L104-L106 — Fixture()
- Fixture · method · L108-L121 — Fixture(java.util.function.Function<Object, String> scope)
- FakeStore · class · L124-L146 — private static final class FakeStore implements RedisCacheStore
- get · method · L129-L134 — @Override public byte[] get(String key)
- put · method · L136-L140 — @Override public void put(String key, byte[] value, Duration ttl)
- evict · method · L142-L145 — @Override public void evict(String key)
