package com.erg.ergspringboot.auth.internal.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.auth.persistence.OutboxEvent;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.auth.persistence.OutboxEventRepository;
import com.erg.ergspringboot.auth.internal.outbox.OutboxPayloadCipher;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransactionalAccountMailSenderTest {
    @Mock private OutboxEventRepository repository;

    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    @Test
    void writesTenantScopedInviteIntentInsteadOfCallingSmtp() {
        TenantContext.set(TenantContext.of("tenant-a", "admin-1", "lms"));
        when(repository.findByTenantIdAndIdempotencyKey(any(), any())).thenReturn(Optional.empty());
        TransactionalAccountMailSender sender = new TransactionalAccountMailSender(repository, new OutboxPayloadCipher("test-key"));

        sender.sendTeacherInvite("teacher@example.com", "Teacher", "one-time");

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(captor.capture());
        OutboxEvent event = captor.getValue();
        assertThat(event.getTenantId()).isEqualTo("tenant-a");
        assertThat(event.getEventType()).isEqualTo("ACCOUNT_TEACHER_INVITE");
        assertThat(event.getStatus()).isEqualTo("pending");
        assertThat(event.getPayload()).doesNotContainKey("recipient");
        assertThat(event.getPayload().toString()).doesNotContain("teacher@example.com").doesNotContain("one-time");
        assertThat(event.getIdempotencyKey()).doesNotContain("teacher@example.com");
        assertThat(new OutboxPayloadCipher("test-key").decrypt(
                (String) event.getPayload().get(TransactionalAccountMailSender.RECIPIENT_CIPHERTEXT)))
                .isEqualTo("teacher@example.com");
    }

    @Test
    void duplicateIntentIsNotInsertedTwice() {
        when(repository.findByTenantIdAndIdempotencyKey(any(), any())).thenReturn(Optional.of(new OutboxEvent()));
        TransactionalAccountMailSender sender = new TransactionalAccountMailSender(repository, new OutboxPayloadCipher("test-key"));

        sender.sendRecoveryEmailCode("teacher@example.com", "Teacher", "123456");

        verify(repository, never()).save(any());
    }

    @Test
    void resetAndPasswordChangedGetTheirOwnEventTypes() {
        when(repository.findByTenantIdAndIdempotencyKey(any(), any())).thenReturn(Optional.empty());
        TransactionalAccountMailSender sender = new TransactionalAccountMailSender(repository, new OutboxPayloadCipher("test-key"));

        sender.sendCredentialReset("teacher@example.com", "Teacher", "one-time");
        sender.sendPasswordChanged("teacher@example.com", "Teacher", java.time.OffsetDateTime.parse("2026-12-01T03:46:00Z"));

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository, org.mockito.Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(OutboxEvent::getEventType)
                .containsExactly("ACCOUNT_CREDENTIAL_RESET", "ACCOUNT_PASSWORD_CHANGED");
        assertThat(captor.getAllValues().toString()).doesNotContain("teacher@example.com").doesNotContain("one-time");
    }
}
