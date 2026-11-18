# src/main/java/com/erg/ergspringboot/users/persistence/auth/RefreshTokenHistory.java

- RefreshTokenHistory · class · L13-L34 — @Entity @Table(name = "refresh_token_history", indexes = { @Index(name = "idx_refresh_token_history_hash", columnList = "token_hash"), @Index(name = "idx_refresh_token_history_session", columnList = "session_id") }) @Data @NoArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class RefreshTokenHistory extends BaseEntity
