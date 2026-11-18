# src/test/java/com/erg/ergspringboot/controller/users/UserControllerContractTest.java

- UserControllerContractTest · class · L42-L347 — class UserControllerContractTest
- createUserContractSupportsAtomicTeacherProvisioning · method · L44-L63 — @Test void createUserContractSupportsAtomicTeacherProvisioning()
- userControllerExposesRecoveryEmailChallengeAndVerificationActions · method · L65-L72 — @Test void userControllerExposesRecoveryEmailChallengeAndVerificationActions()
- clearSecurityContext · method · L74-L77 — @AfterEach void clearSecurityContext()
- getMeReturnsCurrentUserEnvelope · method · L79-L95 — @Test void getMeReturnsCurrentUserEnvelope() throws Exception
- authProfileAliasIsNotMounted · method · L97-L107 — @Test void authProfileAliasIsNotMounted() throws Exception
- patchMeUpdatesProfile · method · L109-L131 — @Test void patchMeUpdatesProfile() throws Exception
- onboardingReturnsCompletedProfileSignal · method · L133-L158 — @Test void onboardingReturnsCompletedProfileSignal() throws Exception
- selfServiceOnboardingIsMountedUnderMe · method · L160-L178 — @Test void selfServiceOnboardingIsMountedUnderMe() throws Exception
- onboardingRoutesAreSelfServiceInsteadOfAdminWorkspaceRoutes · method · L180-L188 — @Test void onboardingRoutesAreSelfServiceInsteadOfAdminWorkspaceRoutes()
- missingUserHeaderReturnsUnauthorized · method · L190-L198 — @Test void missingUserHeaderReturnsUnauthorized() throws Exception
- bulkStatusDeleteAndAssignRolesUseVersionedAdminRoutes · method · L200-L249 — @Test void bulkStatusDeleteAndAssignRolesUseVersionedAdminRoutes() throws Exception
- adminActivityAndPermissionOverridesUseVersionedRoutes · method · L251-L295 — @Test void adminActivityAndPermissionOverridesUseVersionedRoutes() throws Exception
- mockMvc · method · L297-L312 — private MockMvc mockMvc(UserOperations userService)
- userResponse · method · L314-L346 — private UserResponse userResponse(String fullName)
