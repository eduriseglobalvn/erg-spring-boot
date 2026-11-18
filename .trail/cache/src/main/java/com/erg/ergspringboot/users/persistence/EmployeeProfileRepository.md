# src/main/java/com/erg/ergspringboot/users/persistence/EmployeeProfileRepository.java

- EmployeeProfileRepository · interface · L9-L17 — public interface EmployeeProfileRepository extends JpaRepository<EmployeeProfile, String>
- findByUserIdAndTenantId · method · L10-L10 — Optional<EmployeeProfile> findByUserIdAndTenantId(String userId, String tenantId);
- findByTenantIdAndUserIdIn · method · L12-L12 — List<EmployeeProfile> findByTenantIdAndUserIdIn(String tenantId, Collection<String> userIds);
- existsByTenantIdAndEmployeeCodeIgnoreCase · method · L14-L14 — boolean existsByTenantIdAndEmployeeCodeIgnoreCase(String tenantId, String employeeCode);
- existsByTenantIdAndEmployeeCodeIgnoreCaseAndUserIdNot · method · L16-L16 — boolean existsByTenantIdAndEmployeeCodeIgnoreCaseAndUserIdNot(String tenantId, String employeeCode, String userId);
