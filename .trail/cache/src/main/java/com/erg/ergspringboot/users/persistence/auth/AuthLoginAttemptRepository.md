# src/main/java/com/erg/ergspringboot/users/persistence/auth/AuthLoginAttemptRepository.java

- AuthLoginAttemptRepository · interface · L11-L42 — public interface AuthLoginAttemptRepository extends JpaRepository<AuthLoginAttempt, String>
- findByUserIdOrderByCreatedAtDesc · method · L13-L13 — List<AuthLoginAttempt> findByUserIdOrderByCreatedAtDesc(String userId);
- findByUserIdOrderByCreatedAtDesc · method · L15-L15 — List<AuthLoginAttempt> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);
- findByAttemptedEmailIgnoreCaseOrderByCreatedAtDesc · method · L17-L17 — List<AuthLoginAttempt> findByAttemptedEmailIgnoreCaseOrderByCreatedAtDesc(String attemptedEmail);
- findByAttemptedEmailIgnoreCaseOrderByCreatedAtDesc · method · L19-L20 — List<AuthLoginAttempt> findByAttemptedEmailIgnoreCaseOrderByCreatedAtDesc( String attemptedEmail, Pageable pageable);
- countByIpAddressAndResultIn · method · L22-L22 — long countByIpAddressAndResultIn(String ipAddress, Collection<String> results);
- countByAttemptedEmailIgnoreCaseAndResultIn · method · L24-L24 — long countByAttemptedEmailIgnoreCaseAndResultIn(String attemptedEmail, Collection<String> results);
- countByIpAddressAndResultInAndCreatedAtAfter · method · L26-L30 — long countByIpAddressAndResultInAndCreatedAtAfter( String ipAddress, Collection<String> results, OffsetDateTime createdAt );
- countByAttemptedEmailIgnoreCaseAndResultInAndCreatedAtAfter · method · L32-L36 — long countByAttemptedEmailIgnoreCaseAndResultInAndCreatedAtAfter( String attemptedEmail, Collection<String> results, OffsetDateTime createdAt );
- findByTenantIdOrderByCreatedAtDescIdDesc · method · L38-L38 — Page<AuthLoginAttempt> findByTenantIdOrderByCreatedAtDescIdDesc(String tenantId, Pageable pageable);
- findByTenantIdAndUserIdOrderByCreatedAtDescIdDesc · method · L40-L41 — Page<AuthLoginAttempt> findByTenantIdAndUserIdOrderByCreatedAtDescIdDesc( String tenantId, String userId, Pageable pageable);
