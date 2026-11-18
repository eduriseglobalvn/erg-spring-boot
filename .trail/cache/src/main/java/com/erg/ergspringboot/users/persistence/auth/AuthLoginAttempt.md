# src/main/java/com/erg/ergspringboot/users/persistence/auth/AuthLoginAttempt.java

- AuthLoginAttempt · class · L21-L72 — @Entity @Table( name = "auth_login_attempts", indexes = { @Index(name = "idx_auth_login_attempts_user_created", columnList = "user_id, created_at"), @Index(name = "idx_auth_login_attempts_email_created", columnList = "attempted_email, created_at"), @Index(name = "idx_auth_login_attempts_ip_result", columnList = "ip_address, result") } ) @Data @NoArgsConstructor @AllArgsConstructor public class AuthLoginAttempt
