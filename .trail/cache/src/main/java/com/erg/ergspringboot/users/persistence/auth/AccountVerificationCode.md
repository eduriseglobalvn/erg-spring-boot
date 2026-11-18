# src/main/java/com/erg/ergspringboot/users/persistence/auth/AccountVerificationCode.java

- AccountVerificationCode · class · L18-L60 — @Entity @Table( name = "account_verification_codes", indexes = { @Index(name = "idx_account_verification_codes_user_purpose", columnList = "user_id, purpose, expires_at") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class AccountVerificationCode extends BaseEntity
