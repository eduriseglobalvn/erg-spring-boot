# src/test/java/com/erg/ergspringboot/service/authorization/AuthorizationServiceSecurityTest.java

- AuthorizationServiceSecurityTest · class · L34-L151 — @ExtendWith(MockitoExtension.class) class AuthorizationServiceSecurityTest
- setUp · method · L51-L57 — @BeforeEach void setUp()
- bulkRoleAssignmentRejectsForeignOrMissingUsersBeforeMutation · method · L59-L75 — @Test void bulkRoleAssignmentRejectsForeignOrMissingUsersBeforeMutation()
- roleRemovalRejectsForeignUserBeforeLoadingRole · method · L77-L88 — @Test void roleRemovalRejectsForeignUserBeforeLoadingRole()
- effectivePermissionsRejectsForeignUserMetadataLookup · method · L90-L99 — @Test void effectivePermissionsRejectsForeignUserMetadataLookup()
- overrideDeletionRejectsForeignUserBeforeDeletingRecord · method · L101-L112 — @Test void overrideDeletionRejectsForeignUserBeforeDeletingRecord()
- protectedRoleDefinitionCannotBeUpdatedWithoutPlatformWildcard · method · L114-L125 — @Test void protectedRoleDefinitionCannotBeUpdatedWithoutPlatformWildcard()
- protectedRoleDefinitionCannotBeDeletedWithoutPlatformWildcard · method · L127-L133 — @Test void protectedRoleDefinitionCannotBeDeletedWithoutPlatformWildcard()
- ordinaryRoleCatalogNeverExposesGodMode · method · L135-L142 — @Test void ordinaryRoleCatalogNeverExposesGodMode()
- role · method · L144-L150 — private Role role(String name)
