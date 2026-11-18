# src/main/java/com/erg/ergspringboot/enterpriseconnectors/persistence/EnterpriseConnectorRepository.java

- EnterpriseConnectorRepository · interface · L8-L14 — public interface EnterpriseConnectorRepository extends JpaRepository<EnterpriseConnector, String>
- findByTenantIdAndId · method · L9-L9 — Optional<EnterpriseConnector> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndProviderKey · method · L11-L11 — Optional<EnterpriseConnector> findByTenantIdAndProviderKey(String tenantId, String providerKey);
- findTop100ByTenantIdOrderByUpdatedAtDesc · method · L13-L13 — List<EnterpriseConnector> findTop100ByTenantIdOrderByUpdatedAtDesc(String tenantId);
