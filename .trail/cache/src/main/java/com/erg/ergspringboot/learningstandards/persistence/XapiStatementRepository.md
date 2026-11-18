# src/main/java/com/erg/ergspringboot/learningstandards/persistence/XapiStatementRepository.java

- XapiStatementRepository · interface · L7-L11 — public interface XapiStatementRepository extends JpaRepository<XapiStatement, String>
- findByTenantIdAndId · method · L8-L8 — Optional<XapiStatement> findByTenantIdAndId(String tenantId, String id);
- findByTenantIdAndStatementId · method · L10-L10 — Optional<XapiStatement> findByTenantIdAndStatementId(String tenantId, String statementId);
