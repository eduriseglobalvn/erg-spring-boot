# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorOperations.java

- EnterpriseConnectorOperations · class · L16-L57 — @Service public class EnterpriseConnectorOperations
- EnterpriseConnectorOperations · method · L20-L22 — public EnterpriseConnectorOperations(EnterpriseConnectorPort port)
- register · method · L24-L27 — public ConnectorResponse register(UserAccessContext access, RegisterConnectorRequest request, String idempotencyKey, String correlationId)
- connectors · method · L29-L31 — public List<ConnectorResponse> connectors(UserAccessContext access)
- connectorById · method · L33-L35 — public ConnectorResponse connectorById(UserAccessContext access, String connectorId)
- dryRun · method · L37-L40 — public SyncPreviewResponse dryRun(UserAccessContext access, String connectorId, RunRequest request, String idempotencyKey, String correlationId)
- sync · method · L42-L45 — public SyncRunResponse sync(UserAccessContext access, String connectorId, RunRequest request, String idempotencyKey, String correlationId)
- retry · method · L47-L50 — public SyncRunResponse retry(UserAccessContext access, String connectorId, String runId, RetryRequest request, String idempotencyKey, String correlationId)
- deprovision · method · L52-L56 — public DeprovisionResponse deprovision(UserAccessContext access, String connectorId, DeprovisionRequest request, String idempotencyKey, String correlationId)
