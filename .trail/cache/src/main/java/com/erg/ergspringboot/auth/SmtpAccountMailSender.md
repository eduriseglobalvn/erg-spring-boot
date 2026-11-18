# src/main/java/com/erg/ergspringboot/auth/SmtpAccountMailSender.java

- SmtpAccountMailSender · class · L9-L48 — @Service public class SmtpAccountMailSender implements AccountMailSender
- SmtpAccountMailSender · method · L16-L21 — public SmtpAccountMailSender( JavaMailSender mailSender, @Value("${erg.mail.from:noreply@erg.edu.vn}") String fromAddress)
- sendTeacherInvite · method · L23-L29 — @Override public void sendTeacherInvite(String recipient, String fullName, String temporaryCredential)
- sendRecoveryEmailCode · method · L31-L36 — @Override public void sendRecoveryEmailCode(String recipient, String fullName, String code)
- send · method · L38-L47 — private void send(String recipient, String subject, String body)
