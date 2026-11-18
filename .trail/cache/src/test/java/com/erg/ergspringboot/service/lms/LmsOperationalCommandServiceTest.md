# src/test/java/com/erg/ergspringboot/service/lms/LmsOperationalCommandServiceTest.java

- LmsOperationalCommandServiceTest · class · L36-L200 — @ExtendWith(MockitoExtension.class) class LmsOperationalCommandServiceTest
- setUp · method · L51-L54 — @BeforeEach void setUp()
- createsClassOnlyInsideManagedTenantAndSchool · method · L56-L69 — @Test void createsClassOnlyInsideManagedTenantAndSchool()
- rejectsSchoolOutsideAuthenticatedScopeBeforePersistence · method · L71-L80 — @Test void rejectsSchoolOutsideAuthenticatedScopeBeforePersistence()
- rejectsStaleClassVersionAndRequiresVersionOnUpdate · method · L82-L94 — @Test void rejectsStaleClassVersionAndRequiresVersionOnUpdate()
- repeatedImportWithTheSameStudentCodesIsReplaySafe · method · L96-L113 — @Test void repeatedImportWithTheSameStudentCodesIsReplaySafe()
- enrollmentReplayUsesTenantScopedIdempotencyKey · method · L115-L134 — @Test void enrollmentReplayUsesTenantScopedIdempotencyKey()
- updateLinksStudentToExistingTenantLoginAccount · method · L136-L151 — @Test void updateLinksStudentToExistingTenantLoginAccount()
- linkRejectsUnknownOrAlreadyLinkedLoginAccounts · method · L153-L172 — @Test void linkRejectsUnknownOrAlreadyLinkedLoginAccounts()
- school · method · L174-L179 — private EducationUnit school()
- classroom · method · L181-L189 — private Classroom classroom(String id, long version)
- student · method · L191-L199 — private Student student(String id, String code, String name)
