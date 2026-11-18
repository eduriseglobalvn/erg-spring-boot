# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsClassroomService.java

- LmsClassroomService · class · L11-L40 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class LmsClassroomService
- LmsClassroomService · method · L17-L19 — public LmsClassroomService(ClassroomRepository repository)
- findByTenantIdAndId · method · L21-L23 — public Optional<Classroom> findByTenantIdAndId(String tenantId, String id)
- findByTenantIdOrderByNameAsc · method · L25-L27 — public List<Classroom> findByTenantIdOrderByNameAsc(String tenantId)
- findDistinctSchoolIdsByTenant · method · L29-L31 — public List<String> findDistinctSchoolIdsByTenant(String tenantId)
- findByTenantIdAndSchoolIdOrderByNameAsc · method · L33-L35 — public List<Classroom> findByTenantIdAndSchoolIdOrderByNameAsc(String tenantId, String schoolId)
- findByTenantIdAndIdIn · method · L37-L39 — public List<Classroom> findByTenantIdAndIdIn(String tenantId, Collection<String> ids)
