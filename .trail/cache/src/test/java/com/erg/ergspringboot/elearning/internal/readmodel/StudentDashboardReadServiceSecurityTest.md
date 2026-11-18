# src/test/java/com/erg/ergspringboot/elearning/internal/readmodel/StudentDashboardReadServiceSecurityTest.java

- StudentDashboardReadServiceSecurityTest · class · L21-L114 — @ExtendWith(MockitoExtension.class) class StudentDashboardReadServiceSecurityTest
- studentDashboardRejectsTenantSpoofingBeforeRepositoryRead · method · L39-L52 — @Test void studentDashboardRejectsTenantSpoofingBeforeRepositoryRead()
- studentDashboardRejectsWrongPermissionBeforeRepositoryRead · method · L54-L67 — @Test void studentDashboardRejectsWrongPermissionBeforeRepositoryRead()
- studentDashboardRejectsOtherStudentUserIdBeforeRepositoryRead · method · L69-L82 — @Test void studentDashboardRejectsOtherStudentUserIdBeforeRepositoryRead()
- service · method · L84-L92 — private StudentDashboardReadService service()
- scope · method · L94-L113 — private StudentDashboardReadScope scope( String userId, String tenantId, String requestedTenantId, String requestedStudentUserId, List<String> permissions )
