# src/main/java/com/erg/ergspringboot/enterpriseconnectors/persistence/EnterpriseConnectorRunRepository.java

- EnterpriseConnectorRunRepository · interface · L8-L13 — public interface EnterpriseConnectorRunRepository extends JpaRepository<EnterpriseConnectorRun, String>
- findByTenantIdAndId · method · L9-L9 — Optional<EnterpriseConnectorRun> findByTenantIdAndId(String tenantId, String id);
- findTop100ByTenantIdAndConnectorIdOrderByCreatedAtDesc · method · L11-L12 — List<EnterpriseConnectorRun> findTop100ByTenantIdAndConnectorIdOrderByCreatedAtDesc( String tenantId, String connectorId);
