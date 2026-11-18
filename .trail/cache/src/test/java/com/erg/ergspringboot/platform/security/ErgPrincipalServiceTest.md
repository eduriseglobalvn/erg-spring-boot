# src/test/java/com/erg/ergspringboot/platform/security/ErgPrincipalServiceTest.java

- ErgPrincipalServiceTest · class · L24-L215 — @ExtendWith(MockitoExtension.class) class ErgPrincipalServiceTest
- bearerLookupResolvesMissingTenantFromTheServerSideSession · method · L33-L38 — @Test void bearerLookupResolvesMissingTenantFromTheServerSideSession()
- bearerLookupRejectsAmbiguousTokenAcrossTenants · method · L40-L51 — @Test void bearerLookupRejectsAmbiguousTokenAcrossTenants()
- legacyTenantHeaderIsOnlyAConsistencyCheckAgainstResolvedSession · method · L53-L62 — @Test void legacyTenantHeaderIsOnlyAConsistencyCheckAgainstResolvedSession()
- activeSession · method · L64-L75 — private AuthSession activeSession(String tenantId)
- activeSystemScopedRoleContributesRuntimePermission · method · L77-L113 — @Test void activeSystemScopedRoleContributesRuntimePermission()
- systemSuperAdminPrincipalHasPlatformWidePortalEntitlement · method · L115-L143 — @Test void systemSuperAdminPrincipalHasPlatformWidePortalEntitlement()
- systemRoleNameWithoutDatabasePermissionDoesNotGrantPlatformScope · method · L145-L171 — @Test void systemRoleNameWithoutDatabasePermissionDoesNotGrantPlatformScope()
- genericAdminPrincipalUsesCapabilityProjectionInsteadOfLoginPortal · method · L173-L197 — @Test void genericAdminPrincipalUsesCapabilityProjectionInsteadOfLoginPortal()
- inactiveAccountRevocationReportsAccountDisabledInsteadOfGenericUnauthorized · method · L199-L214 — @Test void inactiveAccountRevocationReportsAccountDisabledInsteadOfGenericUnauthorized()
