package com.erg.ergspringboot.auth;

import com.erg.ergspringboot.users.AccountMailSender;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class SmtpAccountMailSender implements AccountMailSender {

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String fromName;
    private final AccountMailTemplates templates;

    /** The sender fallback chain (ERG_MAIL_FROM, SMTP__FROM, spring.mail.username) lives in application.yml. */
    public SmtpAccountMailSender(
            JavaMailSender mailSender,
            @Value("${erg.mail.from:noreply@erg.edu.vn}") String fromAddress,
            @Value("${erg.mail.from-name:ERG EduRise Global}") String fromName,
            @Value("${erg.mail.app-url:https://lms.erg.edu.vn}") String appUrl,
            @Value("${erg.mail.asset-url:https://media.erg.edu.vn/logo}") String assetUrl) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.templates = new AccountMailTemplates(appUrl, assetUrl);
    }

    @Override
    public void sendTeacherInvite(String recipient, String fullName, String temporaryCredential) {
        send(recipient, templates.invite(fullName, recipient, temporaryCredential));
    }

    @Override
    public void sendCredentialReset(String recipient, String fullName, String temporaryCredential) {
        send(recipient, templates.credentialReset(fullName, recipient, temporaryCredential));
    }

    @Override
    public void sendRecoveryEmailCode(String recipient, String fullName, String code) {
        send(recipient, templates.recoveryCode(fullName, code));
    }

    @Override
    public void sendPasswordChanged(String recipient, String fullName, OffsetDateTime changedAt) {
        send(recipient, templates.passwordChanged(fullName, recipient, changedAt));
    }

    private void send(String recipient, AccountMailTemplates.Mail mail) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            // multipart/alternative: clients that refuse HTML still get the plain text.
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            if (fromAddress != null && !fromAddress.isBlank()) {
                // ERG_MAIL_FROM may already be "Name <address>"; wrapping that in a second name makes the relay refuse the sender.
                InternetAddress from = new InternetAddress(fromAddress);
                if (from.getPersonal() == null) from.setPersonal(fromName, StandardCharsets.UTF_8.name());
                helper.setFrom(from);
            }
            helper.setTo(recipient);
            helper.setSubject(mail.subject());
            helper.setText(mail.text(), mail.html());
        } catch (MessagingException | UnsupportedEncodingException failure) {
            throw new MailPreparationException(failure);
        }
        mailSender.send(message);
    }
}
