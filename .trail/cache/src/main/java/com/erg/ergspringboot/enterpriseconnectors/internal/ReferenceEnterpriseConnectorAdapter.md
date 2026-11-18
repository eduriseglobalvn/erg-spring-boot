# src/main/java/com/erg/ergspringboot/enterpriseconnectors/internal/ReferenceEnterpriseConnectorAdapter.java

- ReferenceEnterpriseConnectorAdapter · class · L13-L68 — @Component public class ReferenceEnterpriseConnectorAdapter implements EnterpriseConnectorProviderPort
- adapterKey · method · L18-L21 — @Override public String adapterKey()
- supports · method · L23-L26 — @Override public boolean supports(ProviderKind providerKind)
- preview · method · L28-L35 — @Override public PreviewResult preview(ConnectorDescriptor connector, String cursor)
- sync · method · L37-L43 — @Override public SyncResult sync(ConnectorDescriptor connector, String cursor)
- deprovision · method · L45-L55 — @Override public DeprovisionResult deprovision(ConnectorDescriptor connector, List<String> externalIds)
- ids · method · L57-L67 — private List<String> ids(ConnectorDescriptor connector, String cursor)
