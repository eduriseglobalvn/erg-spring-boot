# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsStudentService.java

- LmsStudentService · class · L9-L30 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class LmsStudentService
- LmsStudentService · method · L15-L17 — public LmsStudentService(StudentRepository repository)
- findFirstByTenantIdAndAuthUserId · method · L19-L21 — public Optional<Student> findFirstByTenantIdAndAuthUserId(String tenantId, String authUserId)
- findByTenantIdAndStudentCode · method · L23-L25 — public Optional<Student> findByTenantIdAndStudentCode(String tenantId, String studentCode)
- findByTenantIdAndId · method · L27-L29 — public Optional<Student> findByTenantIdAndId(String tenantId, String id)
