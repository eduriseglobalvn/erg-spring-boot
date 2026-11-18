# src/main/java/com/erg/ergspringboot/platform/security/OidcIdentityLinkStore.java

- OidcIdentityLinkStore · class · L17-L61 — @Component @ConditionalOnProperty(name = "erg.auth.bff-enabled", havingValue = "true") public class OidcIdentityLinkStore
- OidcIdentityLinkStore · method · L24-L27 — public OidcIdentityLinkStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager)
- linkedUserId · method · L29-L33 — public Optional<String> linkedUserId(String tenantId, String issuer, String subject)
- link · method · L39-L54 — public boolean link(String tenantId, String issuer, String subject, String userId)
- inTenant · method · L56-L60 — private <T> T inTenant(String tenantId, Supplier<T> work)
