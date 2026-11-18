# src/main/java/com/erg/ergspringboot/enterpriseconnectors/EnterpriseConnectorRequests.java

- EnterpriseConnectorRequests · class · L12-L45 — public final class EnterpriseConnectorRequests
- EnterpriseConnectorRequests · method · L13-L14 — private EnterpriseConnectorRequests()
- ProviderKind · enum · L16-L18 — public enum ProviderKind
- RegisterConnectorRequest · struct · L20-L29 — public record RegisterConnectorRequest( @NotNull ProviderKind providerKind, @NotBlank @Size(max = 64) String adapterKey, @NotBlank @Size(max = 96) String providerKey, @NotBlank @Size(max = 255) String displayName, @NotBlank @Size(max = 255) String secretRef, @Size(max = 255) String endpoint, @NotBlank @Size(max = 64) String mappingVersion, @NotNull @Size(max = 32) Map<String, String> fieldMapping)
- RunRequest · struct · L31-L34 — public record RunRequest( @NotNull @PositiveOrZero Long expectedVersion, @Size(max = 96) String cursor)
- RetryRequest · struct · L36-L38 — public record RetryRequest( @NotNull @PositiveOrZero Long expectedVersion)
- DeprovisionRequest · struct · L40-L44 — public record DeprovisionRequest( @NotNull @PositiveOrZero Long expectedVersion, @NotEmpty @Size(max = 100) List<@NotBlank @Size(max = 96) String> externalIds, @NotBlank @Size(max = 255) String reason)
