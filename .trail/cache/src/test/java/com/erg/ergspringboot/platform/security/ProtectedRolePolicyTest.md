# src/test/java/com/erg/ergspringboot/platform/security/ProtectedRolePolicyTest.java

- ProtectedRolePolicyTest · class · L13-L110 — class ProtectedRolePolicyTest
- rejectsCreationOrRenameIntoReservedSystemNamespace · method · L17-L22 — @Test void rejectsCreationOrRenameIntoReservedSystemNamespace()
- delegatedAdministratorCannotGrantProtectedRole · method · L24-L34 — @Test void delegatedAdministratorCannotGrantProtectedRole()
- protectedRoleNameWithoutDatabaseWildcardCannotGrantProtectedRole · method · L36-L43 — @Test void protectedRoleNameWithoutDatabaseWildcardCannotGrantProtectedRole()
- platformSuperAdminCanGrantExistingProtectedRole · method · L45-L51 — @Test void platformSuperAdminCanGrantExistingProtectedRole()
- godModeRemainsUnassignableUntilStepUpAuthenticationExists · method · L53-L60 — @Test void godModeRemainsUnassignableUntilStepUpAuthenticationExists()
- tenantAdminWithWildcardPermissionButNoSystemRoleIsNotPlatformWide · method · L62-L70 — @Test void tenantAdminWithWildcardPermissionButNoSystemRoleIsNotPlatformWide()
- delegatedAdministratorCannotGrantWildcardOrRbacPermissions · method · L72-L82 — @Test void delegatedAdministratorCannotGrantWildcardOrRbacPermissions()
- nobodyCanGrantPermissionsToThemselves · method · L84-L95 — @Test void nobodyCanGrantPermissionsToThemselves()
- principal · method · L97-L102 — private ErgPrincipal principal(List<String> roles, List<String> permissions)
- role · method · L104-L109 — private Role role(String name)
