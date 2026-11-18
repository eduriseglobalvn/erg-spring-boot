# src/test/java/com/erg/ergspringboot/authorization/internal/assignment/ScopedRoleAssignmentServiceTest.java

- ScopedRoleAssignmentServiceTest · class · L31-L155 — @ExtendWith(MockitoExtension.class) class ScopedRoleAssignmentServiceTest
- setUp · method · L39-L43 — @BeforeEach void setUp()
- assignmentPersistsTenantScopeExpiryActorAndAudit · method · L45-L74 — @Test void assignmentPersistsTenantScopeExpiryActorAndAudit()
- revokePersistsActorReasonAndBumpsOnlyTheOwnedTenantUsersAuthorizationVersion · method · L76-L111 — @Test void revokePersistsActorReasonAndBumpsOnlyTheOwnedTenantUsersAuthorizationVersion()
- repeatedRevokeReturnsExistingStateWithoutAnotherVersionChange · method · L113-L135 — @Test void repeatedRevokeReturnsExistingStateWithoutAnotherVersionChange()
- revokeDoesNotExposeOrMutateAnAssignmentOwnedByAnotherTenantUser · method · L137-L154 — @Test void revokeDoesNotExposeOrMutateAnAssignmentOwnedByAnotherTenantUser()
