# src/main/java/com/erg/ergspringboot/auth/internal/mail/TransactionalAccountMailSender.java

- TransactionalAccountMailSender · class · L18-L74 — @Primary @Service public class TransactionalAccountMailSender implements AccountMailSender
- TransactionalAccountMailSender · method · L28-L31 — public TransactionalAccountMailSender(OutboxEventRepository repository, OutboxPayloadCipher cipher)
- sendTeacherInvite · method · L33-L36 — @Override public void sendTeacherInvite(String recipient, String fullName, String temporaryCredential)
- sendRecoveryEmailCode · method · L38-L41 — @Override public void sendRecoveryEmailCode(String recipient, String fullName, String code)
- enqueue · method · L43-L56 — private void enqueue(String eventType, String idempotencyKey, Map<String, Object> payload)
- payload · method · L59-L62 — private Map<String, Object> payload(String recipient, String fullName, String secret)
- safe · method · L64-L64 — private String safe(String value)
- digest · method · L66-L73 — private String digest(String value)
