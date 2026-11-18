# src/main/java/com/erg/ergspringboot/enterpriseconnectors/persistence/EnterpriseConnectorCommandReceiptRepository.java

- EnterpriseConnectorCommandReceiptRepository · interface · L7-L11 — public interface EnterpriseConnectorCommandReceiptRepository extends JpaRepository<EnterpriseConnectorCommandReceipt, String>
- findByTenantIdAndOperationAndIdempotencyKey · method · L9-L10 — Optional<EnterpriseConnectorCommandReceipt> findByTenantIdAndOperationAndIdempotencyKey( String tenantId, String operation, String idempotencyKey);
