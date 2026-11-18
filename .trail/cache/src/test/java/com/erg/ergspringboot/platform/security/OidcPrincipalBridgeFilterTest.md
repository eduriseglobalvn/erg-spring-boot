# src/test/java/com/erg/ergspringboot/platform/security/OidcPrincipalBridgeFilterTest.java

- OidcPrincipalBridgeFilterTest · class · L26-L278 — class OidcPrincipalBridgeFilterTest
- clearSecurityContext · method · L28-L31 — @AfterEach void clearSecurityContext()
- bridgesActiveInternalUserWithDatabaseAuthorizationOnly · method · L33-L65 — @Test void bridgesActiveInternalUserWithDatabaseAuthorizationOnly() throws Exception
- systemRoleNameWithoutDatabaseWildcardDoesNotCreateOidcPlatformAuthority · method · L67-L96 — @Test void systemRoleNameWithoutDatabaseWildcardDoesNotCreateOidcPlatformAuthority() throws Exception
- oidcBridgeDoesNotAuthenticateUserResolvedOutsideRequestedTenant · method · L98-L119 — @Test void oidcBridgeDoesNotAuthenticateUserResolvedOutsideRequestedTenant() throws Exception
- clearsAuthenticationWhenInternalUserIsNotActive · method · L121-L142 — @Test void clearsAuthenticationWhenInternalUserIsNotActive() throws Exception
- clearsAuthenticationWhenOidcIdentityHasNoInternalAccount · method · L144-L160 — @Test void clearsAuthenticationWhenOidcIdentityHasNoInternalAccount() throws Exception
- rejectsClientTenantOverrideWhenVerifiedOidcClaimIsPresent · method · L162-L179 — @Test void rejectsClientTenantOverrideWhenVerifiedOidcClaimIsPresent() throws Exception
- preferredUsernameEqualToAnotherUsersEmailDoesNotTakeOverThatAccount · method · L181-L194 — @Test void preferredUsernameEqualToAnotherUsersEmailDoesNotTakeOverThatAccount() throws Exception
- unverifiedEmailIsNeverUsedForAccountLinking · method · L196-L208 — @Test void unverifiedEmailIsNeverUsedForAccountLinking() throws Exception
- storedIssuerSubjectLinkWinsOverIdentifierClaims · method · L210-L231 — @Test void storedIssuerSubjectLinkWinsOverIdentifierClaims() throws Exception
- accountAlreadyLinkedToAnotherSubjectIsNotTakenOver · method · L233-L252 — @Test void accountAlreadyLinkedToAnotherSubjectIsNotTakenOver() throws Exception
- oidcUser · method · L254-L259 — private static OidcUser oidcUser(String preferredUsername, String email)
- activeUser · method · L261-L277 — private static User activeUser()
