# src/main/java/com/erg/ergspringboot/notifications/delivery/NotificationDeliveryAdapterRegistry.java

- NotificationDeliveryAdapterRegistry · class · L16-L74 — @Component public class NotificationDeliveryAdapterRegistry
- NotificationDeliveryAdapterRegistry · method · L21-L24 — @Autowired public NotificationDeliveryAdapterRegistry(Collection<? extends NotificationDeliveryAdapter> adapters)
- NotificationDeliveryAdapterRegistry · method · L26-L51 — public NotificationDeliveryAdapterRegistry( Collection<? extends NotificationDeliveryAdapter> adapters, Collection<NotificationDeliveryKey> requiredKeys )
- deliver · method · L53-L69 — public SendResult deliver(NotificationDeliveryRequest request)
- keys · method · L71-L73 — public Set<NotificationDeliveryKey> keys()
