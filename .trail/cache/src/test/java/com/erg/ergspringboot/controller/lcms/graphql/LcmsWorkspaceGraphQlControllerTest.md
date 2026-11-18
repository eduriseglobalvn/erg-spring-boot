# src/test/java/com/erg/ergspringboot/controller/lcms/graphql/LcmsWorkspaceGraphQlControllerTest.java

- LcmsWorkspaceGraphQlControllerTest · class · L28-L196 — @ExtendWith(MockitoExtension.class) class LcmsWorkspaceGraphQlControllerTest
- setUp · method · L36-L41 — @BeforeEach void setUp()
- tearDown · method · L43-L46 — @AfterEach void tearDown()
- questionBankWorkspaceRequiresQuizReadAndUsesPrincipalTenant · method · L48-L59 — @Test void questionBankWorkspaceRequiresQuizReadAndUsesPrincipalTenant()
- questionBankWorkspaceRejectsTenantSpoofingBeforeServiceCall · method · L61-L69 — @Test void questionBankWorkspaceRejectsTenantSpoofingBeforeServiceCall()
- accessManagementWorkspaceRequiresScopeReadAndHidesEffectivePermissionsWithoutRbacPermission · method · L71-L82 — @Test void accessManagementWorkspaceRequiresScopeReadAndHidesEffectivePermissionsWithoutRbacPermission()
- accessManagementWorkspaceRejectsMissingScopeReadBeforeServiceCall · method · L84-L92 — @Test void accessManagementWorkspaceRejectsMissingScopeReadBeforeServiceCall()
- accessManagementWorkspaceRejectsTenantSpoofingBeforeServiceCall · method · L94-L102 — @Test void accessManagementWorkspaceRejectsTenantSpoofingBeforeServiceCall()
- accessManagementWorkspaceIncludesEffectivePermissionsWhenAllowed · method · L104-L113 — @Test void accessManagementWorkspaceIncludesEffectivePermissionsWhenAllowed()
- accessManagementWorkspaceIncludesEffectivePermissionsForUsersManage · method · L115-L124 — @Test void accessManagementWorkspaceIncludesEffectivePermissionsForUsersManage()
- accessManagementWorkspaceDeniedRbacPermissionWinsEffectivePermissionGate · method · L126-L139 — @Test void accessManagementWorkspaceDeniedRbacPermissionWinsEffectivePermissionGate()
- accessManagementWorkspaceDeniedWildcardWinsOverWildcardGrantBeforeServiceCall · method · L141-L153 — @Test void accessManagementWorkspaceDeniedWildcardWinsOverWildcardGrantBeforeServiceCall()
- authenticate · method · L155-L159 — private void authenticate(ErgPrincipal principal)
- principal · method · L161-L174 — private ErgPrincipal principal(String tenantId, List<String> permissions, List<String> deniedPermissions)
- questionBank · method · L176-L185 — private QuestionBankWorkspaceResponse questionBank(String tenantId)
- access · method · L187-L195 — private AccessManagementWorkspaceResponse access(String tenantId, boolean effectivePermissionsIncluded)
