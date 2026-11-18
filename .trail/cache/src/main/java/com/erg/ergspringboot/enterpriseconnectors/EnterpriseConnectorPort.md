# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorPort.java

- EnterpriseConnectorPort · interface · L15-L34 — public interface EnterpriseConnectorPort
- register · method · L16-L17 — ConnectorResponse register(UserAccessContext access, RegisterConnectorRequest request, String idempotencyKey, String correlationId);
- connectors · method · L19-L19 — List<ConnectorResponse> connectors(UserAccessContext access);
- connectorById · method · L21-L21 — ConnectorResponse connectorById(UserAccessContext access, String connectorId);
- dryRun · method · L23-L24 — SyncPreviewResponse dryRun(UserAccessContext access, String connectorId, RunRequest request, String idempotencyKey, String correlationId);
- sync · method · L26-L27 — SyncRunResponse sync(UserAccessContext access, String connectorId, RunRequest request, String idempotencyKey, String correlationId);
- retry · method · L29-L30 — SyncRunResponse retry(UserAccessContext access, String connectorId, String runId, RetryRequest request, String idempotencyKey, String correlationId);
- deprovision · method · L32-L33 — DeprovisionResponse deprovision(UserAccessContext access, String connectorId, DeprovisionRequest request, String idempotencyKey, String correlationId);
