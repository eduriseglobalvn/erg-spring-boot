# src/test/java/com/erg/ergspringboot/elearning/internal/readmodel/StudentDashboardReadServiceTest.java

- StudentDashboardReadServiceTest · class · L42-L460 — @ExtendWith(MockitoExtension.class) class StudentDashboardReadServiceTest
- setUp · method · L71-L81 — @BeforeEach void setUp()
- studentDashboardRejectsMissingPermissionBeforeRepositoryRead · method · L83-L92 — @Test void studentDashboardRejectsMissingPermissionBeforeRepositoryRead()
- studentDashboardRejectsTenantSpoofBeforeRepositoryRead · method · L94-L103 — @Test void studentDashboardRejectsTenantSpoofBeforeRepositoryRead()
- studentDashboardRejectsOtherStudentBeforeRepositoryRead · method · L105-L114 — @Test void studentDashboardRejectsOtherStudentBeforeRepositoryRead()
- studentDashboardReturnsSafeFirstSliceWithoutRawAttempts · method · L116-L133 — @Test void studentDashboardReturnsSafeFirstSliceWithoutRawAttempts()
- studentDashboardReturnsBoundedProjectionDataAndCountersWithoutRawAnswers · method · L135-L268 — @Test void studentDashboardReturnsBoundedProjectionDataAndCountersWithoutRawAnswers()
- studentDashboardReadsRecipientAssignmentsEvenWhenClassIsMissing · method · L270-L318 — @Test void studentDashboardReadsRecipientAssignmentsEvenWhenClassIsMissing()
- studentDashboardSelectsRequestedEnrollmentAndScopesEveryAggregateToThatClass · method · L320-L374 — @Test void studentDashboardSelectsRequestedEnrollmentAndScopesEveryAggregateToThatClass()
- announcementContractsExcludeInternalPublishNotesAndTargetingRules · method · L376-L398 — @Test void announcementContractsExcludeInternalPublishNotesAndTargetingRules()
- recordComponentNames · method · L400-L404 — private List<String> recordComponentNames(Class<?> recordType)
- scope · method · L406-L413 — private StudentDashboardReadScope scope( String tenantId, String userId, String requestedTenantId, String requestedStudentUserId )
- scope · method · L415-L435 — private StudentDashboardReadScope scope( String tenantId, String userId, String requestedTenantId, String requestedStudentUserId, String requestedClassId )
- enrollment · method · L437-L447 — private StudentEnrollment enrollment(String id, String classId, String academicYear)
- classroom · method · L449-L459 — private Classroom classroom(String id, String name, String grade)
