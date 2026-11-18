# src/test/java/com/erg/ergspringboot/controller/elearning/graphql/StudentDashboardGraphQlControllerTest.java

- StudentDashboardGraphQlControllerTest · class · L34-L138 — @ExtendWith(MockitoExtension.class) class StudentDashboardGraphQlControllerTest
- setUp · method · L42-L47 — @BeforeEach void setUp()
- tearDown · method · L49-L52 — @AfterEach void tearDown()
- studentDashboardBuildsReadScopeFromAuthenticatedPrincipal · method · L54-L73 — @Test void studentDashboardBuildsReadScopeFromAuthenticatedPrincipal()
- studentDashboardPassesRequestedSelfScopeThroughForServiceEnforcement · method · L75-L91 — @Test void studentDashboardPassesRequestedSelfScopeThroughForServiceEnforcement()
- studentDashboardRejectsMissingPrincipalBeforeServiceCall · method · L93-L98 — @Test void studentDashboardRejectsMissingPrincipalBeforeServiceCall()
- authenticate · method · L100-L104 — private void authenticate(ErgPrincipal principal)
- principal · method · L106-L119 — private ErgPrincipal principal(String userId, String tenantId)
- response · method · L121-L137 — private StudentDashboardResponse response(String tenantId, String userId)
