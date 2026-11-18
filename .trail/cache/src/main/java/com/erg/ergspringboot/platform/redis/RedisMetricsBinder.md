# src/main/java/com/erg/ergspringboot/platform/redis/RedisMetricsBinder.java

- RedisMetricsBinder · class · L12-L70 — public final class RedisMetricsBinder implements MeterBinder
- RedisMetricsBinder · method · L22-L25 — public RedisMetricsBinder(String role, RedisConnectionFactory connectionFactory)
- bindTo · method · L27-L37 — @Override public void bindTo(MeterRegistry registry)
- refresh · method · L39-L52 — @Scheduled(fixedDelayString = "${erg.redis.metrics.refresh-interval:15s}") public void refresh()
- gauge · method · L54-L56 — private void gauge(MeterRegistry registry, String name, String unit, AtomicLong value)
- number · method · L58-L64 — private long number(Properties info, String key)
- memoryRatio · method · L66-L69 — private double memoryRatio()
