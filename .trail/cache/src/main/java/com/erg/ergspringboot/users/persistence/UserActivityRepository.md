# src/main/java/com/erg/ergspringboot/users/persistence/UserActivityRepository.java

- UserActivityRepository · interface · L8-L17 — public interface UserActivityRepository extends JpaRepository<UserActivity, String>
- findByTargetUserIdAndTenantIdOrderByCreatedAtDescIdDesc · method · L10-L11 — Page<UserActivity> findByTargetUserIdAndTenantIdOrderByCreatedAtDescIdDesc( String targetUserId, String tenantId, Pageable pageable);
- findByTenantIdOrderByCreatedAtDescIdDesc · method · L13-L13 — Page<UserActivity> findByTenantIdOrderByCreatedAtDescIdDesc(String tenantId, Pageable pageable);
- findByTenantIdAndTargetUserIdOrderByCreatedAtDescIdDesc · method · L15-L16 — Page<UserActivity> findByTenantIdAndTargetUserIdOrderByCreatedAtDescIdDesc( String tenantId, String targetUserId, Pageable pageable);
