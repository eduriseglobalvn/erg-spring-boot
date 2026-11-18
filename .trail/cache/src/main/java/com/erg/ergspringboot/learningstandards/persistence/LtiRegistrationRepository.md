# src/main/java/com/erg/ergspringboot/learningstandards/persistence/LtiRegistrationRepository.java

- LtiRegistrationRepository · interface · L8-L14 — public interface LtiRegistrationRepository extends JpaRepository<LtiRegistration, String>
- findByTenantIdAndId · method · L9-L9 — Optional<LtiRegistration> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndIssuerAndClientId · method · L11-L11 — Optional<LtiRegistration> findByTenantIdAndIssuerAndClientId(String tenantId, String issuer, String clientId);
- findTop100ByTenantIdOrderByUpdatedAtDesc · method · L13-L13 — List<LtiRegistration> findTop100ByTenantIdOrderByUpdatedAtDesc(String tenantId);
