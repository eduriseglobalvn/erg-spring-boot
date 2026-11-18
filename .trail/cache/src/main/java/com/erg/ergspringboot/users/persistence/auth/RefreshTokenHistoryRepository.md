# src/main/java/com/erg/ergspringboot/users/persistence/auth/RefreshTokenHistoryRepository.java

- RefreshTokenHistoryRepository · interface · L8-L11 — public interface RefreshTokenHistoryRepository extends JpaRepository<RefreshTokenHistory, String>
- findByTokenHash · method · L9-L9 — Optional<RefreshTokenHistory> findByTokenHash(String tokenHash);
- deleteByConsumedAtBefore · method · L10-L10 — long deleteByConsumedAtBefore(OffsetDateTime cutoff);
