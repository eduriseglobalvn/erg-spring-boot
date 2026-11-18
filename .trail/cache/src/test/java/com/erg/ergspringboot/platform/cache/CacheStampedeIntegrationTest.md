# src/test/java/com/erg/ergspringboot/platform/cache/CacheStampedeIntegrationTest.java

- CacheStampedeIntegrationTest · class · L16-L79 — class CacheStampedeIntegrationTest
- oneProcessExecutesOneLoaderForConcurrentMisses · method · L18-L57 — @Test void oneProcessExecutesOneLoaderForConcurrentMisses() throws Exception
- {anonymous} · class · L24-L28 — new RedisCacheStore()
- get · method · L25-L25 — public byte[] get(String key)
- put · method · L26-L26 — public void put(String key, byte[] value, Duration ttl)
- evict · method · L27-L27 — public void evict(String key)
- rejectsASecondIndependentMissWhenLoadAdmissionIsFull · method · L59-L78 — @Test void rejectsASecondIndependentMissWhenLoadAdmissionIsFull() throws Exception
