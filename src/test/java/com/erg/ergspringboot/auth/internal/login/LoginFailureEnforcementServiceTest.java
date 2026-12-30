package com.erg.ergspringboot.auth.internal.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttempt;
import com.erg.ergspringboot.users.persistence.auth.LoginAttemptSignal;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class LoginFailureEnforcementServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private AuthSessionRepository sessionRepository;
    @Mock private AuthLoginAttemptRepository attemptRepository;

    @Test
    @ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void aWrongPasswordLeavesALogLineWithTheReasonAndNoEmail(org.springframework.boot.test.system.CapturedOutput output) {
        User user = user();
        new LoginFailureEnforcementService(userRepository, sessionRepository, attemptRepository).recordFailure(
                user, "teacher@example.com", null, "lms", "invalid_credentials", false);
        assertThat(output).contains("AUTH_LOGIN_FAILED user=" + user.getId() + " portal=lms reason=invalid_credentials")
                .doesNotContain("teacher@example.com");
    }

    @Test
    void invalidCredentialsNeverLockVictimAccountFromAttackerControlledFailures() throws Exception {
        User user = user();
        AuthSession session = session();
        when(attemptRepository.countByAttemptedEmailIgnoreCaseAndResultInAndCreatedAtAfter(
                eq("teacher@example.com"), any(), any())).thenReturn(5L);
        when(attemptRepository.countByIpAddressAndResultInAndCreatedAtAfter(
                eq("127.0.0.1"), any(), any())).thenReturn(1L);

        LoginFailureEnforcementService service = new LoginFailureEnforcementService(
                userRepository, sessionRepository, attemptRepository);
        service.recordInvalidCredentials(
                user,
                "teacher@example.com",
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", "fp"),
                "lms"
        );

        Transactional transactional = LoginFailureEnforcementService.class
                .getMethod("recordInvalidCredentials", User.class, String.class, AuthClientContext.class, String.class)
                .getAnnotation(Transactional.class);
        assertThat(transactional).isNotNull();
        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRES_NEW);

        ArgumentCaptor<AuthLoginAttempt> attempt = ArgumentCaptor.forClass(AuthLoginAttempt.class);
        verify(attemptRepository).save(attempt.capture());
        assertThat(attempt.getValue().getTenantId()).isEqualTo("tenant-a");
        assertThat(attempt.getValue().getResult()).isEqualTo("FAILED");
        assertThat(user.getStatus()).isEqualTo("ACTIVE");
        assertThat(session.getRevokedReason()).isNull();
        verify(userRepository, never()).save(user);
        verify(sessionRepository, never()).saveAll(any());
    }

    /** X-003: a failed login is in the audit log, without the typed email. */
    @Test
    void failedLoginIsAuditedWithoutTheEmail() {
        com.erg.ergspringboot.audit.AuditOperations audit = org.mockito.Mockito.mock(com.erg.ergspringboot.audit.AuditOperations.class);
        LoginFailureEnforcementService service = new LoginFailureEnforcementService(userRepository, sessionRepository, attemptRepository);
        service.setAuditOperations(audit);

        service.recordFailure(user(), "teacher@example.com",
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", "fp"), "lms", "invalid_credentials", false);

        ArgumentCaptor<com.erg.ergspringboot.audit.AuditRecord> record = ArgumentCaptor.forClass(com.erg.ergspringboot.audit.AuditRecord.class);
        verify(audit).capture(record.capture());
        assertThat(record.getValue().action()).isEqualTo("auth.login.failed");
        assertThat(record.getValue().outcome()).isEqualTo(com.erg.ergspringboot.audit.AuditOutcome.FAILURE);
        assertThat(record.getValue().resourceId()).isEqualTo("user-1");
        assertThat(record.getValue().tenantId()).isEqualTo("tenant-a");
        assertThat(record.getValue().details()).containsEntry("reason", "invalid_credentials").containsEntry("ip", "127.0.0.1");
        assertThat(record.getValue().details().toString()).doesNotContain("teacher@example.com");
    }

    @Test
    void credentialResetLiftsTheTemporaryLockout() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<AuthLoginAttempt> failures = java.util.stream.IntStream.range(0, 20).mapToObj(i -> attempt("FAILED", now.minusMinutes(2))).toList();
        LoginFailureEnforcementService service = new LoginFailureEnforcementService(userRepository, sessionRepository, attemptRepository);

        when(attemptRepository.findSignalsByUserId(eq("user-1"), any())).thenReturn(signals(failures));
        assertThat(service.temporarilyLockedUntil(user())).contains(now.minusMinutes(2).plusMinutes(5));

        List<AuthLoginAttempt> afterReset = new java.util.ArrayList<>(failures);
        afterReset.add(0, attempt(AuthLoginAttemptRepository.RESULT_RESET, now.minusMinutes(1)));
        when(attemptRepository.findSignalsByUserId(eq("user-1"), any())).thenReturn(signals(afterReset));
        assertThat(service.temporarilyLockedUntil(user())).isEmpty();
    }

    private static java.util.List<LoginAttemptSignal> signals(List<AuthLoginAttempt> attempts) {
        return attempts.stream().map(a -> new LoginAttemptSignal(a.getResult(), a.getReason(), a.getCreatedAt())).toList();
    }

    private AuthLoginAttempt attempt(String result, OffsetDateTime at) {
        AuthLoginAttempt attempt = new AuthLoginAttempt();
        attempt.setResult(result);
        attempt.setReason("FAILED".equals(result) ? "invalid_credentials" : "credential_reset");
        attempt.setCreatedAt(at);
        return attempt;
    }

    private User user() {
        User user = new User();
        user.setId("user-1");
        user.setEmail("teacher@example.com");
        user.setTenantId("tenant-a");
        user.setStatus("ACTIVE");
        return user;
    }

    private AuthSession session() {
        AuthSession session = new AuthSession();
        session.setId("session-db-1");
        session.setSessionId("session-1");
        session.setUserId("user-1");
        session.setTenantId("tenant-a");
        session.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(1));
        return session;
    }
}
