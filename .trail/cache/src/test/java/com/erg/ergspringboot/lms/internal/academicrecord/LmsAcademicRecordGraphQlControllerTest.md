# src/test/java/com/erg/ergspringboot/lms/internal/academicrecord/LmsAcademicRecordGraphQlControllerTest.java

- LmsAcademicRecordGraphQlControllerTest · class · L31-L85 — @ExtendWith(MockitoExtension.class) class LmsAcademicRecordGraphQlControllerTest
- clear · method · L35-L35 — @AfterEach void clear()
- attendanceReadDerivesTenantAndChecksClassScope · method · L37-L46 — @Test void attendanceReadDerivesTenantAndChecksClassScope()
- attendanceWriteUsesAuthenticatedActor · method · L48-L61 — @Test void attendanceWriteUsesAuthenticatedActor()
- rejectsCrossTenantBeforeService · method · L63-L70 — @Test void rejectsCrossTenantBeforeService()
- controller · method · L72-L74 — private LmsAcademicRecordGraphQlController controller()
- authenticate · method · L76-L78 — private void authenticate(ErgPrincipal principal)
- principal · method · L80-L84 — private ErgPrincipal principal(String userId, String tenantId, List<String> classIds)
