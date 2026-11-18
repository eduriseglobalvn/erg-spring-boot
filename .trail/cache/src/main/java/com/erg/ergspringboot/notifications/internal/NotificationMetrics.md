# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationMetrics.java

- NotificationMetrics · class · L17-L121 — @Component public class NotificationMetrics
- NotificationMetrics · method · L38-L59 — public NotificationMetrics( ObjectProvider<MeterRegistry> meterRegistry, NotificationOutboxRepository outboxRepository, NotificationDeviceRegistrationRepository deviceRepository )
- created · method · L61-L68 — public void created(String eventType, String portal, int recipients, int outbox)
- sendResult · method · L70-L83 — public void sendResult(String targetKind, String errorCode, boolean success, long durationMs)
- staleDisabled · method · L85-L89 — public void staleDisabled(int count)
- eventTypeTag · method · L91-L93 — static String eventTypeTag(String eventType)
- portalTag · method · L95-L97 — static String portalTag(String portal)
- errorCodeTag · method · L99-L105 — static String errorCodeTag(String errorCode)
- bounded · method · L107-L114 — private static String bounded(String value, Set<String> allowed, boolean upperCase)
- maintenance · method · L116-L120 — private static double maintenance(Supplier<Long> count)
