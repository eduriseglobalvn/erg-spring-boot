# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/OutcomeCertificateRepository.java

- OutcomeCertificateRepository · interface · L8-L18 — public interface OutcomeCertificateRepository extends JpaRepository<OutcomeCertificate, String>
- findByTenantIdAndId · method · L9-L9 — Optional<OutcomeCertificate> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndCertificateNumber · method · L10-L10 — Optional<OutcomeCertificate> findByTenantIdAndCertificateNumber(String tenantId, String certificateNumber);
- findByTenantIdAndVerificationId · method · L11-L11 — Optional<OutcomeCertificate> findByTenantIdAndVerificationId(String tenantId, String verificationId);
- findByTenantIdAndLearnerIdAndLearningPathId · method · L12-L13 — Optional<OutcomeCertificate> findByTenantIdAndLearnerIdAndLearningPathId( String tenantId, String learnerId, String learningPathId);
- findTop100ByTenantIdAndLearnerIdOrderByIssuedAtDesc · method · L14-L15 — List<OutcomeCertificate> findTop100ByTenantIdAndLearnerIdOrderByIssuedAtDesc( String tenantId, String learnerId);
- findAllByTenantIdAndLearnerIdOrderByIssuedAtDesc · method · L16-L17 — List<OutcomeCertificate> findAllByTenantIdAndLearnerIdOrderByIssuedAtDesc( String tenantId, String learnerId);
