package com.erg.ergspringboot.auth.internal.outbox;

import com.erg.ergspringboot.auth.persistence.OutboxEvent;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.auth.persistence.OutboxEventRepository;
import com.erg.ergspringboot.auth.SmtpAccountMailSender;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Bounded, lease-based dispatcher for durable external side effects. */
@Service
@ConditionalOnProperty(prefix = "erg.outbox.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TransactionalOutboxWorker {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TransactionalOutboxWorker.class);
    private static final int BATCH_SIZE = 50;
    private static final int MAX_ATTEMPTS = 8;
    private static final Duration LEASE = Duration.ofSeconds(60);
    /** Stop dispatching once the batch has run this long; the rest stay leased and are reclaimed after {@link #LEASE}. */
    private static final Duration RUN_BUDGET = Duration.ofSeconds(20);
    /** Per-instance lease owner (host:UUID), stored in outbox_events.locked_by (V120). */
    static final String WORKER_ID = workerId();
    private final OutboxEventRepository repository;
    private final SmtpAccountMailSender smtp;
    private final OutboxPayloadCipher cipher;
    private final TransactionTemplate transaction;

    public TransactionalOutboxWorker(
            OutboxEventRepository repository,
            SmtpAccountMailSender smtp,
            OutboxPayloadCipher cipher,
            PlatformTransactionManager transactionManager
    ) {
        this.repository = repository;
        this.smtp = smtp;
        this.cipher = cipher;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${erg.outbox.worker.fixed-delay-ms:5000}")
    public void scheduledRun() { runDueBatch(); }

    public int runDueBatch() {
        List<OutboxEvent> due;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            due = transaction.execute(status -> {
                OffsetDateTime now = OffsetDateTime.now();
                List<OutboxEvent> events = repository.findDueForUpdate(now, BATCH_SIZE);
                OffsetDateTime lease = now.plus(LEASE);
                events.forEach(event -> {
                    event.setStatus("processing");
                    event.setLeaseUntil(lease);
                });
                if (!events.isEmpty()) {
                    repository.saveAll(events);
                    repository.flush();
                    repository.markLockedBy(events.stream().map(OutboxEvent::getId).toList(), WORKER_ID);
                }
                return events;
            });
        }
        if (due == null) return 0;
        long deadline = System.nanoTime() + RUN_BUDGET.toNanos();
        for (OutboxEvent event : due) {
            if (System.nanoTime() - deadline >= 0) break;
            if (renewLease(event)) dispatch(event);
        }
        return due.size();
    }

    /** Re-arms the lease per item so a slow batch is never reclaimed and re-sent by another instance (C15). */
    private boolean renewLease(OutboxEvent event) {
        try (TenantContext.Scope ignored = TenantContext.scope(
                TenantContext.of(event.getTenantId(), null, "system"))) {
            Integer renewed = transaction.execute(status ->
                    repository.renewLease(event.getId(), WORKER_ID, OffsetDateTime.now().plus(LEASE)));
            if (renewed != null && renewed > 0) return true;
            log.warn("Outbox event {} skipped: lease renewal matched no row", event.getId());
            return false;
        }
    }

    private static String workerId() {
        String host;
        try {
            host = java.net.InetAddress.getLocalHost().getHostName();
        } catch (java.net.UnknownHostException | SecurityException exception) {
            host = "unknown-host";
        }
        return (host.length() <= 59 ? host : host.substring(0, 59)) + ":" + java.util.UUID.randomUUID();
    }

    private void dispatch(OutboxEvent event) {
        // The failure transition must run inside the tenant scope too: without app.tenant_id, RLS hides the
        // row, findLeasedForUpdate finds nothing and the event stays "processing" forever with no error.
        try (TenantContext.Scope ignored = TenantContext.scope(
                TenantContext.of(event.getTenantId(), null, "system"))) {
            dispatchInScope(event);
        }
    }

    private void dispatchInScope(OutboxEvent event) {
        try {
            Map<String, Object> payload = event.getPayload() == null ? Map.of() : event.getPayload();
            String encryptedRecipient = string(payload, "recipientCiphertext");
            String recipient = encryptedRecipient.isEmpty() ? string(payload, "recipient") : cipher.decrypt(encryptedRecipient);
            String fullName = string(payload, "fullName");
            if ("ACCOUNT_TEACHER_INVITE".equals(event.getEventType())) {
                smtp.sendTeacherInvite(recipient, fullName, cipher.decrypt(string(payload, "secret")));
            } else if ("ACCOUNT_CREDENTIAL_RESET".equals(event.getEventType())) {
                smtp.sendCredentialReset(recipient, fullName, cipher.decrypt(string(payload, "secret")));
            } else if ("ACCOUNT_PASSWORD_CHANGED".equals(event.getEventType())) {
                smtp.sendPasswordChanged(recipient, fullName,
                        java.time.OffsetDateTime.parse(cipher.decrypt(string(payload, "secret"))));
            } else if ("ACCOUNT_RECOVERY_CODE".equals(event.getEventType())) {
                smtp.sendRecoveryEmailCode(recipient, fullName, cipher.decrypt(string(payload, "secret")));
            } else {
                throw new IllegalArgumentException("unsupported outbox event type: " + event.getEventType());
            }
            transition(event.getId(), true, null);
        } catch (RuntimeException failure) {
            // Provider messages often echo the recipient address; log and persist only the failure type.
            log.warn("Outbox event {} ({}) dispatch failed: {}", event.getId(), event.getEventType(),
                    failure.getClass().getName());
            transition(event.getId(), false, failure.getClass().getSimpleName());
        }
    }

    private void transition(String id, boolean success, String error) {
        // Only the current lease owner may record the outcome; a lost lease means another instance owns it.
        transaction.executeWithoutResult(status -> repository.findLeasedForUpdate(id, WORKER_ID).ifPresentOrElse(event -> {
            event.setAttempts(event.getAttempts() + 1);
            event.setLeaseUntil(null);
            event.setLastError(error == null ? null : error.substring(0, Math.min(1000, error.length())));
            if (success) {
                event.setStatus("sent");
                event.setCompletedAt(OffsetDateTime.now());
            } else if (event.getAttempts() >= MAX_ATTEMPTS) {
                event.setStatus("dead");
            } else {
                event.setStatus("retry");
                event.setAvailableAt(OffsetDateTime.now().plusSeconds(Math.min(300, 1L << Math.min(8, event.getAttempts()))));
            }
            repository.save(event);
        }, () -> log.warn("Outbox event {} result not recorded: lease lost or row not visible", id)));
    }

    private String string(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        return value == null ? "" : String.valueOf(value);
    }
}
