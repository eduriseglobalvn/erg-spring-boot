# src/test/java/com/erg/ergspringboot/users/UserQueryUseCaseArchitectureTest.java

- UserQueryUseCaseArchitectureTest · class · L11-L95 — class UserQueryUseCaseArchitectureTest
- userQueriesLiveInTheUsersModuleInsteadOfTheLegacyMonolith · method · L13-L23 — @Test void userQueriesLiveInTheUsersModuleInsteadOfTheLegacyMonolith() throws Exception
- profileMutationsLiveInTheirOwnUseCase · method · L25-L33 — @Test void profileMutationsLiveInTheirOwnUseCase() throws Exception
- passwordMutationsLiveInTheirOwnUseCase · method · L35-L42 — @Test void passwordMutationsLiveInTheirOwnUseCase() throws Exception
- sessionMutationsLiveInTheirOwnUseCase · method · L44-L53 — @Test void sessionMutationsLiveInTheirOwnUseCase() throws Exception
- accountProvisioningLivesInItsOwnUseCase · method · L55-L62 — @Test void accountProvisioningLivesInItsOwnUseCase() throws Exception
- accountLifecycleLivesInItsOwnUseCase · method · L64-L71 — @Test void accountLifecycleLivesInItsOwnUseCase() throws Exception
- roleAndPermissionMutationsLiveInTheirOwnUseCase · method · L73-L80 — @Test void roleAndPermissionMutationsLiveInTheirOwnUseCase() throws Exception
- legacyUserServiceSource · method · L83-L86 — private static String legacyUserServiceSource() throws java.io.IOException
- publicUsersFacadeDoesNotStoreTheLegacyMonolith · method · L88-L94 — @Test void publicUsersFacadeDoesNotStoreTheLegacyMonolith()
