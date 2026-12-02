package com.erg.ergspringboot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;

class AccountMailTemplatesTest {
    private final AccountMailTemplates templates =
            new AccountMailTemplates("https://lms.example.test/", "https://media.example.test/logo/");

    @Test
    void recoveryCodePrintsTheCodeAndTheLifetimeTheServiceEnforces() {
        AccountMailTemplates.Mail mail = templates.recoveryCode("Nguyễn Văn Mẫu", "482913");

        assertThat(mail.subject()).isEqualTo("482913 là mã xác minh ERG của bạn");
        assertThat(mail.text()).contains("482913").contains("10 phút").contains("5 lần");
        assertThat(mail.html()).contains(">482913<").contains("10 phút").contains("Nguyễn Văn Mẫu")
                .contains("https://media.example.test/logo/bg.jpg").contains("https://media.example.test/logo/pwa.png");
    }

    @Test
    void recoveryCodeButtonOpensTheCopyPageWithTheCodeInTheFragment() {
        AccountMailTemplates.Mail mail = templates.recoveryCode("Teacher One", "482913");

        assertThat(mail.html()).contains("href=\"https://lms.example.test/copy-code#482913\"").contains("Sao chép mã");
        assertThat(mail.html()).doesNotContain("copy-code?");
    }

    @Test
    void inviteCarriesLoginNamePasswordAndSignInLink() {
        AccountMailTemplates.Mail mail = templates.invite("Teacher One", "teacher@example.com", "Tmp-Aa1!");

        assertThat(mail.subject()).isEqualTo("Chào mừng bạn đến với ERG, Teacher One");
        assertThat(mail.text()).contains("teacher@example.com").contains("Tmp-Aa1!").contains("https://lms.example.test");
        assertThat(mail.html()).contains("teacher@example.com").contains("Tmp-Aa1!")
                .contains("href=\"https://lms.example.test\"").contains("Ba bước để bắt đầu");
    }

    @Test
    void credentialResetDoesNotClaimTheAccountWasJustCreated() {
        AccountMailTemplates.Mail mail = templates.credentialReset("Teacher One", "teacher@example.com", "Tmp-Aa1!");

        assertThat(mail.subject()).isEqualTo("Mật khẩu ERG của bạn đã được đặt lại");
        assertThat(mail.html()).contains("Tmp-Aa1!").doesNotContain("Chào mừng");
        assertThat(mail.text()).contains("Tmp-Aa1!").doesNotContain("Chào mừng");
    }

    @Test
    void passwordChangedShowsVietnamTimeAndNoSecret() {
        AccountMailTemplates.Mail mail = templates.passwordChanged(
                "Teacher One", "teacher@example.com", OffsetDateTime.parse("2026-12-01T03:46:00Z"));

        assertThat(mail.text()).contains("10:46 ngày 01/12/2026");
        assertThat(mail.html()).contains("10:46 ngày 01/12/2026").contains("teacher@example.com");
    }

    @Test
    void namesTypedByPeopleAreEscapedAndCannotBreakTheSubject() {
        AccountMailTemplates.Mail mail = templates.invite("<b>Eve</b>\r\nBcc: x@evil.test", "eve@example.com", "p<w>&d");

        assertThat(mail.subject()).doesNotContain("\r").doesNotContain("\n");
        assertThat(mail.html()).doesNotContain("<b>Eve</b>").contains("&lt;b&gt;Eve&lt;/b&gt;").contains("p&lt;w&gt;&amp;d");
    }

    @Test
    void smtpSenderSendsPlainTextAndHtmlWithTheDisplayName() throws Exception {
        JavaMailSender javaMail = mock(JavaMailSender.class);
        when(javaMail.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        SmtpAccountMailSender sender = new SmtpAccountMailSender(javaMail, "noreply@example.test", "ERG EduRise Global",
                "https://lms.example.test", "https://media.example.test/logo");

        sender.sendRecoveryEmailCode("teacher@example.com", "Teacher One", "482913");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMail).send(captor.capture());
        verify(javaMail, org.mockito.Mockito.never()).send(any(org.springframework.mail.SimpleMailMessage.class));
        MimeMessage message = captor.getValue();
        message.saveChanges();
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        message.writeTo(raw);
        String wire = raw.toString(StandardCharsets.UTF_8);
        assertThat(message.getSubject()).isEqualTo("482913 là mã xác minh ERG của bạn");
        assertThat(((InternetAddress) message.getFrom()[0]).getPersonal()).isEqualTo("ERG EduRise Global");
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("teacher@example.com");
        assertThat(wire).contains("multipart/alternative").contains("text/plain").contains("text/html");
    }

    @Test
    void senderConfiguredAsNameAndAddressKeepsItsOwnNameAndAValidAddress() throws Exception {
        JavaMailSender javaMail = mock(JavaMailSender.class);
        when(javaMail.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        SmtpAccountMailSender sender = new SmtpAccountMailSender(javaMail, "[No-Reply] EDURISE GLOBAL <noreply@example.test>",
                "ERG EduRise Global", "https://lms.example.test", "https://media.example.test/logo");

        sender.sendRecoveryEmailCode("teacher@example.com", "Teacher One", "482913");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMail).send(captor.capture());
        InternetAddress from = (InternetAddress) captor.getValue().getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("noreply@example.test");
        assertThat(from.getPersonal()).isEqualTo("[No-Reply] EDURISE GLOBAL");
    }
}
