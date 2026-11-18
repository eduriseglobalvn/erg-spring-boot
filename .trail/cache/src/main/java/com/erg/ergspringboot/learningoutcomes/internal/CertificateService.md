# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/CertificateService.java

- CertificateService · class · L39-L188 — @Service public class CertificateService
- CertificateService · method · L51-L66 — public CertificateService( OutcomeCertificateRepository certificates, LearningPathCompletionRepository completions, LearningPathLookup lookup, OutcomeVisibilityPolicy visibility, OutcomeReceiptStore receipts, OutcomeAuditTrail audit, ApplicationEventPublisher events)
- issueCertificate · method · L68-L121 — @Transactional("postgresTransactionManager") public CertificateResponse issueCertificate(UserAccessContext access, IssueCertificateRequest request, String idempotencyKey, String correlationId)
- revokeCertificate · method · L123-L159 — @Transactional("postgresTransactionManager") public CertificateResponse revokeCertificate(UserAccessContext access, String certificateId, RevokeCertificateRequest request, String idempotencyKey, String correlationId)
- verifyCertificate · method · L161-L170 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public CertificateResponse verifyCertificate(UserAccessContext access, String verificationId)
- certificates · method · L172-L182 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public List<CertificateResponse> certificates(UserAccessContext access, String learnerId)
- findCertificate · method · L184-L187 — private OutcomeCertificate findCertificate(String tenant, String id)
