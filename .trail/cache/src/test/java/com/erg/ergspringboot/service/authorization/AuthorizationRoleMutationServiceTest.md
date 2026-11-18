# src/test/java/com/erg/ergspringboot/service/authorization/AuthorizationRoleMutationServiceTest.java

- AuthorizationRoleMutationServiceTest · class · L40-L186 — @ExtendWith(MockitoExtension.class) class AuthorizationRoleMutationServiceTest
- setUp · method · L54-L65 — @BeforeEach void setUp()
- roleCreationWritesRequestAwareAuditWithoutInventingAffectedUsers · method · L67-L79 — @Test void roleCreationWritesRequestAwareAuditWithoutInventingAffectedUsers()
- roleUpdateBumpsDirectAndActiveScopedUsersAndAuditsTheMutation · method · L81-L108 — @Test void roleUpdateBumpsDirectAndActiveScopedUsersAndAuditsTheMutation()
- roleDeletionCapturesAffectedUsersBeforeDeleteAndPublishesVersionChanges · method · L110-L125 — @Test void roleDeletionCapturesAffectedUsersBeforeDeleteAndPublishesVersionChanges()
- directRoleRemovalBumpsTheTargetUsersAuthorizationVersion · method · L127-L140 — @Test void directRoleRemovalBumpsTheTargetUsersAuthorizationVersion()
- directPermissionOverrideBumpsTheTargetUsersAuthorizationVersion · method · L142-L166 — @Test void directPermissionOverrideBumpsTheTargetUsersAuthorizationVersion()
- tenantAdminWithoutPlatformRoleCannotDefineRoles · method · L168-L177 — @Test void tenantAdminWithoutPlatformRoleCannotDefineRoles()
- role · method · L179-L185 — private Role role(String id, String name)
