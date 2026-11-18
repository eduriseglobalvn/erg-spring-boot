# src/main/java/com/erg/ergspringboot/auth/internal/credential/PasswordService.java

- PasswordService · class · L8-L35 — @Service public class PasswordService implements CredentialHasher
- hash · method · L14-L17 — @Override public String hash(String rawPassword)
- matches · method · L19-L29 — @Override public boolean matches(String rawPassword, String storedHash)
- burnUnknownAccountCheck · method · L32-L34 — public void burnUnknownAccountCheck(String rawPassword)
