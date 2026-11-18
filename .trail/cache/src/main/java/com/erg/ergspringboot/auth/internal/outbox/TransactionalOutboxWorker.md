# src/main/java/com/erg/ergspringboot/auth/internal/outbox/TransactionalOutboxWorker.java

- TransactionalOutboxWorker · class · L18-L136 — @Service @ConditionalOnProperty(prefix = "erg.outbox.worker", name = "enabled", havingValue = "true", matchIfMissing = true) public class TransactionalOutboxWorker
- TransactionalOutboxWorker · method · L31-L41 — public TransactionalOutboxWorker( OutboxEventRepository repository, SmtpAccountMailSender smtp, OutboxPayloadCipher cipher, PlatformTransactionManager transactionManager )
- scheduledRun · method · L43-L44 — @Scheduled(fixedDelayString = "${erg.outbox.worker.fixed-delay-ms:5000}") public void scheduledRun()
- runDueBatch · method · L46-L70 — public int runDueBatch()
- renewLease · method · L73-L80 — private boolean renewLease(OutboxEvent event)
- workerId · method · L82-L90 — private static String workerId()
- dispatch · method · L92-L111 — private void dispatch(OutboxEvent event)
- transition · method · L113-L130 — private void transition(String id, boolean success, String error)
- string · method · L132-L135 — private String string(Map<String, Object> payload, String key)
