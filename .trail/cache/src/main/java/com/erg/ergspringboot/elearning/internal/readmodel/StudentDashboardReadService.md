# src/main/java/com/erg/ergspringboot/elearning/internal/readmodel/StudentDashboardReadService.java

- StudentDashboardReadService · class · L43-L307 — @Service @Transactional(readOnly = true) public class StudentDashboardReadService
- StudentDashboardReadService · method · L60-L79 — @Autowired public StudentDashboardReadService( AssignmentRepository assignmentRepository, AttemptRepository attemptRepository, StudentRepository studentRepository, UserRepository userRepository, ErgPolicyService policyService, StudentDashboardAnnouncementReadPort announcementReadPort, StudentEnrollmentRepository studentEnrollmentRepository, ClassroomRepository classroomRepository )
- StudentDashboardReadService · method · L81-L99 — public StudentDashboardReadService( AssignmentRepository assignmentRepository, AttemptRepository attemptRepository, StudentRepository studentRepository, UserRepository userRepository, ErgPolicyService policyService, StudentDashboardAnnouncementReadPort announcementReadPort )
- StudentDashboardReadService · method · L101-L118 — public StudentDashboardReadService( AssignmentRepository assignmentRepository, AttemptRepository attemptRepository, StudentRepository studentRepository, UserRepository userRepository, ErgPolicyService policyService )
- studentDashboard · method · L120-L204 — @Cacheable( cacheNames = "studentDashboard", key = "{#scope.userId(), #scope.tenantId(), #scope.requestedTenantId(), #scope.requestedStudentUserId(), #scope.requestedClassId()}", unless = "#result == null" ) public StudentDashboardResponse studentDashboard(StudentDashboardReadScope scope)
- legacyActiveAssignmentCount · method · L206-L212 — private long legacyActiveAssignmentCount( StudentDashboardReadScope scope, String academicClassId, String studentId )
- legacyPendingActionCount · method · L214-L220 — private long legacyPendingActionCount( StudentDashboardReadScope scope, String academicClassId, String studentId )
- classMemberships · method · L222-L260 — private List<StudentDashboardClassMembershipResponse> classMemberships( StudentDashboardReadScope scope, Student student )
- selectedClassId · method · L262-L282 — private String selectedClassId( StudentDashboardReadScope scope, Student student, List<StudentDashboardClassMembershipResponse> memberships )
- assertPermission · method · L284-L288 — private void assertPermission(StudentDashboardReadScope scope)
- assertTenantSelfScope · method · L290-L299 — private void assertTenantSelfScope(StudentDashboardReadScope scope)
- requireScope · method · L301-L306 — private StudentDashboardReadScope requireScope(StudentDashboardReadScope scope)
