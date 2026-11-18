# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorProviderPort.java

- EnterpriseConnectorProviderPort · interface · L6-L33 — public interface EnterpriseConnectorProviderPort
- adapterKey · method · L7-L7 — String adapterKey();
- supports · method · L9-L9 — boolean supports(EnterpriseConnectorRequests.ProviderKind providerKind);
- preview · method · L11-L11 — PreviewResult preview(ConnectorDescriptor connector, String cursor);
- sync · method · L13-L13 — SyncResult sync(ConnectorDescriptor connector, String cursor);
- deprovision · method · L15-L15 — DeprovisionResult deprovision(ConnectorDescriptor connector, List<String> externalIds);
- ConnectorDescriptor · struct · L17-L22 — record ConnectorDescriptor( String providerKey, EnterpriseConnectorRequests.ProviderKind providerKind, String mappingVersion, String mappingHash)
- PreviewResult · struct · L24-L25 — record PreviewResult(int additions, int updates, int removals, List<String> sampleExternalIds)
- SyncResult · struct · L27-L29 — record SyncResult(int processed, int created, int updated, int failed, int retryCount, String status, String errorCode)
- DeprovisionResult · struct · L31-L32 — record DeprovisionResult(int deprovisioned, int skipped, String status)
