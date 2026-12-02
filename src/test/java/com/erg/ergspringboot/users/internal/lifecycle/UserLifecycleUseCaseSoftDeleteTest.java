package com.erg.ergspringboot.users.internal.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.request.users.UserRequests.BulkDeleteRequest;
import com.erg.ergspringboot.common.request.users.UserRequests.BulkStatusRequest;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class UserLifecycleUseCaseSoftDeleteTest {

    private final UserRepository users = mock(UserRepository.class);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final UserSoftDeleteStore store = mock(UserSoftDeleteStore.class);
    private final UserLifecycleUseCase useCase =
            new UserLifecycleUseCase(users, sessions, mock(UserActivityRepository.class), store);

    @Test
    void deleteIsSoftAndRestorableWithin30Days() {
        User user = user("usr_1");
        AuthSession session = new AuthSession();
        when(users.findByIdAndTenantId("usr_1", "erg")).thenReturn(Optional.of(user));
        when(sessions.findByUserIdInAndTenantIdAndRevokedAtIsNull(List.of("usr_1"), "erg")).thenReturn(List.of(session));

        assertThat(useCase.delete("usr_1", "erg").modifiedCount()).isEqualTo(1);

        verify(users, never()).delete(any());
        verify(users, never()).deleteAll(any());
        assertThat(user.getStatus()).isEqualTo("DELETED");
        assertThat(user.getPasswordHash()).isNull();
        // PII is kept for the restore window; the purge job anonymises it afterwards.
        assertThat(user.getEmail()).isEqualTo("usr_1@example.test");
        assertThat(user.getFullName()).isEqualTo("Some Person");
        assertThat(user.getAuthzVersion()).isEqualTo(2L);
        assertThat(session.getRevokedAt()).isNotNull();
        assertThat(session.getRevokedReason()).isEqualTo("status_changed_deleted");
        verify(store).mark(eq(List.of("usr_1")), any(OffsetDateTime.class),
                org.mockito.ArgumentMatchers.argThat(purge -> purge.isAfter(OffsetDateTime.now(ZoneOffset.UTC).plusDays(29))));
    }

    @Test
    void restoreWithinWindowBringsAccountBackInactive() {
        User user = user("usr_1");
        user.setStatus("DELETED");
        when(users.findByIdAndTenantId("usr_1", "erg")).thenReturn(Optional.of(user));
        when(store.purgeAfter("usr_1")).thenReturn(Optional.of(OffsetDateTime.now(ZoneOffset.UTC).plusDays(5)));

        useCase.restore("usr_1", "erg", null);

        assertThat(user.getStatus()).isEqualTo("INACTIVE");
        assertThat(user.getMustChangePassword()).isTrue();
        verify(store).restore("usr_1");
    }

    @Test
    void restoreAfterWindowIsRejected() {
        User user = user("usr_1");
        user.setStatus("DELETED");
        when(users.findByIdAndTenantId("usr_1", "erg")).thenReturn(Optional.of(user));
        when(store.purgeAfter("usr_1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.restore("usr_1", "erg", null)).isInstanceOf(BadRequestException.class);
        verify(store, never()).restore(any());
    }

    @Test
    void bulkDeleteSoftDeletesEveryUser() {
        User first = user("usr_1");
        User second = user("usr_2");
        when(users.findByTenantIdAndIdInAnyStatus(eq("erg"), any())).thenReturn(List.of(first, second));

        useCase.bulkDelete("erg", new BulkDeleteRequest(List.of("usr_1", "usr_2")));

        verify(users, never()).deleteAll(any());
        verify(store).mark(eq(List.of("usr_1", "usr_2")), any(), any());
        assertThat(List.of(first.getStatus(), second.getStatus())).containsOnly("DELETED");
    }

    @Test
    void alreadyDeletedUserIsNotFound() {
        User user = user("usr_1");
        user.setStatus("DELETED");
        when(users.findByIdAndTenantId("usr_1", "erg")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> useCase.delete("usr_1", "erg")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void purgeJobAnonymisesAccountsPastTheWindowOnly() {
        User user = user("usr_1");
        user.setStatus("DELETED");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        when(store.dueForPurge(now)).thenReturn(List.of("usr_1"));
        when(users.findById("usr_1")).thenReturn(Optional.of(user));

        assertThat(new UserPurgeJob(users, store).purgeDue(now)).isEqualTo(1);

        assertThat(user.getEmail()).isEqualTo("deleted-usr_1@deleted.invalid");
        assertThat(user.getFullName()).isEqualTo("Deleted user");
        assertThat(user.getPhone()).isNull();
        assertThat(user.getRecoveryEmail()).isNull();
        verify(store).finishPurge("usr_1");
    }

    private static User user(String id) {
        User user = new User();
        user.setId(id);
        user.setTenantId("erg");
        user.setStatus("ACTIVE");
        user.setEmail(id + "@example.test");
        user.setUsername(id);
        user.setPasswordHash("not-a-real-hash");
        user.setFullName("Some Person");
        user.setPhone("000");
        user.setAddress("somewhere");
        user.setDateOfBirth("2000-01-01");
        user.setRecoveryEmail("recovery@example.test");
        return user;
    }

    @Test
    void bulkStatusWritesOneAuditRowPerUser() {
        UserActivityRepository activities = mock(UserActivityRepository.class);
        UserLifecycleUseCase audited = new UserLifecycleUseCase(users, sessions, activities, store);
        when(users.findByTenantIdAndIdInAnyStatus(eq("erg"), any())).thenReturn(List.of(user("usr_1"), user("usr_2")));

        audited.bulkStatus("erg", new BulkStatusRequest(List.of("usr_1", "usr_2"), "BLOCKED"));

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Iterable<com.erg.ergspringboot.users.persistence.UserActivity>> saved =
                org.mockito.ArgumentCaptor.forClass(Iterable.class);
        verify(activities).saveAll(saved.capture());
        assertThat(saved.getValue()).hasSize(2).allMatch(a -> "EMPLOYEE_STATUS_CHANGED".equals(a.getAction()));
        verify(activities, never()).save(any());
        // one sessions query for the batch, not one per user
        verify(sessions).findByUserIdInAndTenantIdAndRevokedAtIsNull(List.of("usr_1", "usr_2"), "erg");
        verify(users, never()).findByIdAndTenantId(any(), any());
    }

    @Test
    void permanentDeleteAnonymisesNowAndCleansLinksWithoutRestoreWindow() {
        UserActivityRepository activities = mock(UserActivityRepository.class);
        UserLifecycleUseCase audited = new UserLifecycleUseCase(users, sessions, activities, store);
        User user = user("usr_1");
        user.setRoles(new java.util.LinkedHashSet<>(List.of(new com.erg.ergspringboot.users.persistence.authorization.Role())));
        AuthSession session = new AuthSession();
        when(users.findByIdAndTenantId("usr_1", "erg")).thenReturn(Optional.of(user));
        when(sessions.findByUserIdInAndTenantIdAndRevokedAtIsNull(List.of("usr_1"), "erg")).thenReturn(List.of(session));

        audited.purge("usr_1", "erg", new com.erg.ergspringboot.users.UserAuditContext("sa-1", "req-1", null, null));

        verify(users, never()).delete(any());
        assertThat(user.getStatus()).isEqualTo("DELETED");
        assertThat(user.getPasswordHash()).isNull();
        // identifiers are freed for a new account
        assertThat(user.getEmail()).isEqualTo("deleted-usr_1@deleted.invalid");
        assertThat(user.getUsername()).isNull();
        assertThat(user.getPhone()).isNull();
        assertThat(user.getFullName()).isEqualTo("Deleted user");
        assertThat(user.getRoles()).isEmpty();
        assertThat(session.getRevokedAt()).isNotNull();
        verify(store).purgeNow(eq("usr_1"), eq("sa-1"), any(OffsetDateTime.class));
        verify(store, never()).mark(any(), any(), any());
        org.mockito.ArgumentCaptor<com.erg.ergspringboot.users.persistence.UserActivity> audit =
                org.mockito.ArgumentCaptor.forClass(com.erg.ergspringboot.users.persistence.UserActivity.class);
        verify(activities).save(audit.capture());
        assertThat(audit.getValue().getAction()).isEqualTo("USER_PURGED");
        assertThat(audit.getValue().getUserId()).isEqualTo("sa-1");
        assertThat(audit.getValue().getTargetUserId()).isEqualTo("usr_1");
    }

    @Test
    void permanentDeleteOfAnAlreadyDeletedAccountIsNotFound() {
        User user = user("usr_1");
        user.setStatus("DELETED");
        when(users.findByIdAndTenantId("usr_1", "erg")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> useCase.purge("usr_1", "erg", null)).isInstanceOf(ResourceNotFoundException.class);
        verify(store, never()).purgeNow(any(), any(), any());
    }

    @Test
    void oneFailingAccountDoesNotStopTheRestOfThePurge() {
        User ok = user("usr_2");
        ok.setStatus("DELETED");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        when(store.dueForPurge(now)).thenReturn(List.of("usr_1", "usr_2"));
        when(users.findById("usr_1")).thenThrow(new IllegalStateException("boom"));
        when(users.findById("usr_2")).thenReturn(Optional.of(ok));
        var tx = new org.springframework.transaction.support.TransactionTemplate(
                mock(org.springframework.transaction.PlatformTransactionManager.class));

        assertThat(new UserPurgeJob(users, store, null, tx).purgeDue(now)).isEqualTo(1);

        assertThat(ok.getEmail()).isEqualTo("deleted-usr_2@deleted.invalid");
        verify(store, never()).finishPurge("usr_1");
        verify(store).finishPurge("usr_2");
    }
}
