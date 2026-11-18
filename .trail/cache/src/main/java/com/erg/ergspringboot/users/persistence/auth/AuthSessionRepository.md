# src/main/java/com/erg/ergspringboot/users/persistence/auth/AuthSessionRepository.java

- AuthSessionRepository · interface · L16-L70 — public interface AuthSessionRepository extends JpaRepository<AuthSession, String>
- findBySessionIdAndTenantId · method · L18-L18 — Optional<AuthSession> findBySessionIdAndTenantId(String sessionId, String tenantId);
- findWithUserBySessionIdAndTenantId · method · L20-L21 — @EntityGraph(attributePaths = {"user", "user.roles", "user.roles.permissions", "user.permissionOverrides", "user.accessScopes"}) Optional<AuthSession> findWithUserBySessionIdAndTenantId(String sessionId, String tenantId);
- findPrincipalByAccessTokenHashAndTenantId · method · L23-L24 — @EntityGraph(attributePaths = {"user", "user.roles", "user.roles.permissions", "user.permissionOverrides", "user.accessScopes"}) Optional<AuthSession> findPrincipalByAccessTokenHashAndTenantId(String accessTokenHash, String tenantId);
- findByAccessTokenHash · method · L31-L32 — @EntityGraph(attributePaths = {"user", "user.roles", "user.roles.permissions", "user.permissionOverrides", "user.accessScopes"}) List<AuthSession> findByAccessTokenHash(String accessTokenHash);
- findByRefreshTokenHashAndTenantId · method · L34-L34 — Optional<AuthSession> findByRefreshTokenHashAndTenantId(String refreshTokenHash, String tenantId);
- findByRefreshTokenHash · method · L36-L36 — Optional<AuthSession> findByRefreshTokenHash(String refreshTokenHash);
- lockByRefreshTokenHash · method · L38-L40 — @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select session from AuthSession session where session.refreshTokenHash = :refreshTokenHash") Optional<AuthSession> lockByRefreshTokenHash(@Param("refreshTokenHash") String refreshTokenHash);
- findByPreviousRefreshTokenHash · method · L42-L42 — Optional<AuthSession> findByPreviousRefreshTokenHash(String previousRefreshTokenHash);
- findByAccessTokenHashAndTenantId · method · L44-L44 — Optional<AuthSession> findByAccessTokenHashAndTenantId(String accessTokenHash, String tenantId);
- findByUserIdAndTenantIdOrderByLastActiveAtDesc · method · L46-L46 — List<AuthSession> findByUserIdAndTenantIdOrderByLastActiveAtDesc(String userId, String tenantId);
- findByUserIdAndTenantIdAndRevokedAtIsNull · method · L48-L48 — List<AuthSession> findByUserIdAndTenantIdAndRevokedAtIsNull(String userId, String tenantId);
- findBySessionIdAndUserIdAndTenantId · method · L50-L50 — Optional<AuthSession> findBySessionIdAndUserIdAndTenantId(String sessionId, String userId, String tenantId);
- findByUserIdInAndTenantIdAndRevokedAtIsNull · method · L52-L52 — List<AuthSession> findByUserIdInAndTenantIdAndRevokedAtIsNull(Collection<String> userIds, String tenantId);
- findSecurityFeedByTenant · method · L54-L59 — @Query(""" select session from AuthSession session where session.tenantId = :tenantId order by coalesce(session.revokedAt, session.createdAt) desc, session.id desc """) Page<AuthSession> findSecurityFeedByTenant(@Param("tenantId") String tenantId, Pageable pageable);
- findSecurityFeedByTenantAndUser · method · L61-L69 — @Query(""" select session from AuthSession session where session.tenantId = :tenantId and session.userId = :userId order by coalesce(session.revokedAt, session.createdAt) desc, session.id desc """) Page<AuthSession> findSecurityFeedByTenantAndUser( @Param("tenantId") String tenantId, @Param("userId") String userId, Pageable pageable);
