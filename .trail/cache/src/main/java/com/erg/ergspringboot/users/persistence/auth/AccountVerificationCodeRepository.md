# src/main/java/com/erg/ergspringboot/users/persistence/auth/AccountVerificationCodeRepository.java

- AccountVerificationCodeRepository · interface · L7-L11 — public interface AccountVerificationCodeRepository extends JpaRepository<AccountVerificationCode, String>
- findFirstByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc · method · L9-L10 — Optional<AccountVerificationCode> findFirstByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc( String userId, String purpose);
