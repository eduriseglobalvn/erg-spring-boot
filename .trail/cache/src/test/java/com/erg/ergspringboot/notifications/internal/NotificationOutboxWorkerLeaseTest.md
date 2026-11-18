# src/test/java/com/erg/ergspringboot/notifications/internal/NotificationOutboxWorkerLeaseTest.java

- NotificationOutboxWorkerLeaseTest · class · L32-L100 — @ExtendWith(MockitoExtension.class) class NotificationOutboxWorkerLeaseTest
- workerIdIsUniquePerInstanceNotAConstant · method · L43-L46 — @Test void workerIdIsUniquePerInstanceNotAConstant()
- rowWhoseLeaseWasReclaimedIsNotSent · method · L48-L59 — @Test void rowWhoseLeaseWasReclaimedIsNotSent()
- resultIsDiscardedWhenLeaseIsLostDuringSend · method · L61-L80 — @Test void resultIsDiscardedWhenLeaseIsLostDuringSend()
- row · method · L82-L94 — private NotificationOutboxEntity row(String id)
- worker · method · L96-L99 — private NotificationOutboxWorker worker()
