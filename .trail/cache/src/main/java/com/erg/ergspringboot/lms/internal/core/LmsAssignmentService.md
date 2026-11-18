# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAssignmentService.java

- LmsAssignmentService · class · L13-L40 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class LmsAssignmentService
- LmsAssignmentService · method · L19-L21 — public LmsAssignmentService(AssignmentRepository repository)
- findByTenantIdAndId · method · L23-L25 — public Optional<Assignment> findByTenantIdAndId(String tenantId, String id)
- findByTenantIdAndIdIn · method · L27-L29 — public List<Assignment> findByTenantIdAndIdIn(String tenantId, Collection<String> ids)
- findByTenantIdAndQuizId · method · L31-L33 — public List<Assignment> findByTenantIdAndQuizId(String tenantId, String quizId)
- findStudentAssignments · method · L35-L39 — public Page<Assignment> findStudentAssignments( String tenantId, String studentId, String academicClassId, Pageable pageable )
