# src/test/java/com/erg/ergspringboot/controller/lms/graphql/LmsClassWorkspaceGraphQlControllerTest.java

- LmsClassWorkspaceGraphQlControllerTest · class · L28-L268 — @ExtendWith(MockitoExtension.class) class LmsClassWorkspaceGraphQlControllerTest
- setUp · method · L36-L41 — @BeforeEach void setUp()
- tearDown · method · L43-L46 — @AfterEach void tearDown()
- classWorkspaceUsesPrincipalTenantAndManagedClassScope · method · L48-L64 — @Test void classWorkspaceUsesPrincipalTenantAndManagedClassScope()
- classWorkspaceAllowsManagedSchoolScopeOnlyWhenRequestIsSchoolBoundBeforeRead · method · L66-L82 — @Test void classWorkspaceAllowsManagedSchoolScopeOnlyWhenRequestIsSchoolBoundBeforeRead()
- classWorkspaceRejectsSchoolScopeWithoutSchoolBoundInputBeforeRepositoryRead · method · L84-L98 — @Test void classWorkspaceRejectsSchoolScopeWithoutSchoolBoundInputBeforeRepositoryRead()
- classWorkspaceRejectsTenantSpoofing · method · L100-L114 — @Test void classWorkspaceRejectsTenantSpoofing()
- classWorkspaceRejectsUnmanagedSchoolScope · method · L116-L130 — @Test void classWorkspaceRejectsUnmanagedSchoolScope()
- classWorkspaceRejectsReturnedClassOutsideManagedSchoolScope · method · L132-L147 — @Test void classWorkspaceRejectsReturnedClassOutsideManagedSchoolScope()
- classWorkspaceRejectsDeniedPermissionEvenWhenGranted · method · L149-L163 — @Test void classWorkspaceRejectsDeniedPermissionEvenWhenGranted()
- classWorkspaceRejectsMissingPermission · method · L165-L179 — @Test void classWorkspaceRejectsMissingPermission()
- classWorkspaceIncludesScoreSummaryOnlyWithGradePermission · method · L181-L197 — @Test void classWorkspaceIncludesScoreSummaryOnlyWithGradePermission()
- classWorkspaceIncludesRiskSummaryWithProgressPermissionWithoutScoreSummary · method · L199-L215 — @Test void classWorkspaceIncludesRiskSummaryWithProgressPermissionWithoutScoreSummary()
- authenticate · method · L217-L221 — private void authenticate(ErgPrincipal principal)
- principal · method · L223-L245 — private ErgPrincipal principal( String tenantId, List<String> permissions, List<String> deniedPermissions, List<String> managedClassIds, List<String> managedEducationUnitIds )
- response · method · L247-L267 — private ClassWorkspaceResponse response(String tenantId, String schoolId)
