# src/test/java/com/erg/ergspringboot/notifications/internal/NotificationOutboxWorkerReplayTest.java

- NotificationOutboxWorkerReplayTest · class · L33-L109 — @ExtendWith(MockitoExtension.class) class NotificationOutboxWorkerReplayTest
- replayResetsDeadRowsToRetryWithFreshAttemptState · method · L51-L70 — @Test void replayResetsDeadRowsToRetryWithFreshAttemptState()
- replayIgnoresBlankTenantAndDoesNotTouchTheStore · method · L72-L79 — @Test void replayIgnoresBlankTenantAndDoesNotTouchTheStore()
- deadRow · method · L81-L95 — private NotificationOutboxEntity deadRow(String id, String tenantId)
- worker · method · L97-L108 — private NotificationOutboxWorker worker()
