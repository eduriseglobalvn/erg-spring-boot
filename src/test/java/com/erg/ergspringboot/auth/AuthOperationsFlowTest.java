package com.erg.ergspringboot.auth;

import com.erg.ergspringboot.auth.internal.login.AuthLoginRateLimiter;
import com.erg.ergspringboot.auth.internal.login.LoginFailureEnforcementService;
import com.erg.ergspringboot.auth.internal.credential.PasswordService;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

import com.erg.ergspringboot.auth.internal.login.AuthLoginUseCase;
import com.erg.ergspringboot.auth.internal.refresh.AuthRefreshUseCase;
import com.erg.ergspringboot.auth.internal.security.AuthSecurityQueryUseCase;
import com.erg.ergspringboot.auth.internal.session.AuthSessionLifecycleUseCase;
import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.request.auth.AuthRequests.LoginRequest;
import com.erg.ergspringboot.common.request.auth.AuthRequests.RefreshRequest;
import com.erg.ergspringboot.common.response.auth.AuthResponses.AuthResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.IpSecurityStatusResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.LoginAttemptResponse;
import com.erg.ergspringboot.exception.auth.AuthFailure;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.users.persistence.auth.AuthDeviceApproval;
import com.erg.ergspringboot.users.persistence.auth.AuthDeviceApprovalRepository;
import com.erg.ergspringboot.auth.NewDeviceSignedIn;
import org.springframework.context.ApplicationEventPublisher;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttempt;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.auth.SecurityEventRepository;
import com.erg.ergspringboot.users.persistence.auth.RefreshTokenHistoryRepository;
import com.erg.ergspringboot.users.persistence.auth.RefreshTokenHistory;
import com.erg.ergspringboot.users.persistence.auth.SecurityEvent;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import java.time.OffsetDateTime;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;

@ExtendWith(MockitoExtension.class)
class AuthOperationsFlowTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuthSessionRepository sessionRepository;

    @Mock
    private AuthLoginAttemptRepository loginAttemptRepository;

    @Mock
    private SecurityEventRepository securityEventRepository;

    @Mock
    private UserRoleAssignmentRepository userRoleAssignmentRepository;

    @Mock
    private LoginFailureEnforcementService loginFailureEnforcementService;
    @Mock private RefreshTokenHistoryRepository refreshTokenHistoryRepository;

    private PasswordService passwordService;
    private AuthTokenService tokenService;
    private AuthLoginUseCase loginFlow;
    private AuthOperations authService;

    @BeforeEach
    void setUp() {
        passwordService = new PasswordService(new com.erg.ergspringboot.platform.security.ErgAuthProperties());
        tokenService = new AuthTokenService();
        loginFlow = new AuthLoginUseCase(
                userRepository,
                sessionRepository,
                loginAttemptRepository,
                passwordService,
                tokenService
        );
        loginFlow.setSecurityEventRepository(securityEventRepository);
        loginFlow.setUserRoleAssignmentRepository(userRoleAssignmentRepository);
        AuthRefreshUseCase refreshFlow = new AuthRefreshUseCase(sessionRepository, tokenService, userRepository);
        refreshFlow.setSecurityEventRepository(securityEventRepository);
        refreshFlow.setRefreshTokenHistoryRepository(refreshTokenHistoryRepository);
        authService = new AuthOperations(
                loginFlow,
                refreshFlow,
                new AuthSessionLifecycleUseCase(sessionRepository, org.mockito.Mockito.mock(RealtimeHub.class)),
                new AuthSecurityQueryUseCase(loginAttemptRepository),
                null);
        lenient().when(userRepository.lockIdForSessionMutation(any(String.class)))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(0)));
    }

    @Test
    void loginIssuesTokensAndStoresHashedRefreshTokenForActiveUser() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        Permission lmsRead = new Permission();
        lmsRead.setName("lms.classes.read");
        Permission lcmsPublish = new Permission();
        lcmsPublish.setName("lcms.quiz.publish");
        Role role = new Role();
        role.setName("teacher");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(lmsRead, lcmsPublish,
                perm("admin.workspace.access"), perm("teacher.workspace.access"))));
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        stubLogin("active@example.com").thenReturn(Optional.of(user));

        AuthResponse response = authService.login(
                new LoginRequest("ACTIVE@example.com", "secret123", "web-1", "Chrome", "fingerprint", "lms", true),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", "fingerprint")
        );

        ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
        verify(sessionRepository).save(sessionCaptor.capture());
        verify(userRepository).save(user);
        verify(userRepository).lockIdForSessionMutation("user-1");

        AuthSession session = sessionCaptor.getValue();
        assertEquals("user-1", session.getUserId());
        assertEquals("web-1", session.getDeviceId());
        assertEquals("Chrome", session.getDeviceName());
        assertEquals("fingerprint", session.getDeviceFingerprint());
        assertEquals("127.0.0.1", session.getIpAddress());
        // Staff (admin included) who tick "ghi nhớ đăng nhập" get a 7-day sliding session (BUG-PR-001).
        assertEquals(Duration.ofDays(7), Duration.between(session.getLastActiveAt(), session.getExpiresAt()));
        assertTrue(session.isRememberMe());
        assertTrue(session.isRememberStaff());
        assertNotEquals(response.refreshToken(), session.getRefreshTokenHash());

        assertEquals("active@example.com", response.user().email());
        assertNotNull(response.user().lifecycle());
        assertEquals("ACTIVE", response.user().lifecycle().status());
        assertEquals("Bearer", response.tokenType());
        assertFalse(response.accessToken().isBlank());
        assertFalse(response.refreshToken().isBlank());
        assertEquals(900, response.expiresIn());
        assertEquals(1L, user.getLoginCount());
        assertNotNull(user.getLastLoginAt());
        assertEquals(List.of("admin.workspace.access", "lcms.quiz.publish", "lms.classes.read", "teacher.workspace.access"),
                response.permissions());
        assertEquals(List.of("lcms", "lms"), response.portals());
        // the frontend opens workspaces from this claim only
        assertEquals(List.of("ADMIN", "TEACHER"), response.workspaces());
    }

    @Test
    void refreshRotationRetainsOnlyPreviousTokenHashForReplayDetection() {
        String refreshToken = "refresh-token-current";
        String currentHash = tokenService.hashToken(refreshToken);
        AuthSession session = session("session-1", "user-1", "tenant-a");
        session.setRefreshTokenHash(currentHash);
        when(sessionRepository.lockByRefreshTokenHash(currentHash)).thenReturn(Optional.of(session));
        when(userRepository.findByIdAndTenantId("user-1", "tenant-a"))
                .thenReturn(Optional.of(activeUser("user-1", "active@example.com", "secret123")));

        authService.refresh(new RefreshRequest(refreshToken, "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a"));

        assertEquals(currentHash, session.getPreviousRefreshTokenHash());
        assertNotNull(session.getRefreshTokenRotatedAt());
        assertNotEquals(currentHash, session.getRefreshTokenHash());
        verify(sessionRepository).save(session);
        ArgumentCaptor<RefreshTokenHistory> history = ArgumentCaptor.forClass(RefreshTokenHistory.class);
        verify(refreshTokenHistoryRepository).save(history.capture());
        assertEquals(currentHash, history.getValue().getTokenHash());
        assertEquals("session-1", history.getValue().getSessionId());
    }

    @Test
    void refreshRejectsSessionWhoseUserIsNoLongerActive() {
        String refreshToken = "refresh-token-banned";
        String currentHash = tokenService.hashToken(refreshToken);
        AuthSession session = session("session-1", "user-1", "tenant-a");
        session.setRefreshTokenHash(currentHash);
        User banned = activeUser("user-1", "banned@example.com", "secret123");
        banned.setStatus("BANNED");
        when(sessionRepository.lockByRefreshTokenHash(currentHash)).thenReturn(Optional.of(session));
        when(userRepository.findByIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(banned));

        assertThrows(AuthFailure.InvalidToken.class, () -> authService.refresh(
                new RefreshRequest(refreshToken, "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a")));

        assertEquals(currentHash, session.getRefreshTokenHash());
        org.mockito.Mockito.verify(sessionRepository, org.mockito.Mockito.never()).save(session);
    }

    @Test
    void refreshUseCaseKeepsReplayRevocationWhenRejectingTheToken() throws Exception {
        org.springframework.transaction.annotation.Transactional tx = com.erg.ergspringboot.auth.internal.refresh
                .AuthRefreshUseCase.class.getMethod("refresh", RefreshRequest.class, AuthClientContext.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class);

        assertTrue(List.of(tx.noRollbackFor()).contains(AuthFailure.InvalidToken.class));
    }

    @Test
    void reusedPreviousRefreshTokenRevokesOnlyThatSessionAndEmitsHighSeverityEvent() {
        String stolenToken = "already-rotated-token";
        String stolenHash = tokenService.hashToken(stolenToken);
        AuthSession replayed = session("replayed", "user-1", "tenant-a");
        replayed.setPreviousRefreshTokenHash(stolenHash);
        AuthSession other = session("other", "user-1", "tenant-a");
        when(sessionRepository.lockByRefreshTokenHash(stolenHash)).thenReturn(Optional.empty());
        when(sessionRepository.findByPreviousRefreshTokenHash(stolenHash)).thenReturn(Optional.of(replayed));

        assertThrows(AuthFailure.InvalidToken.class, () -> authService.refresh(
                new RefreshRequest(stolenToken, "attacker-device"),
                new AuthClientContext("198.51.100.66", "Attacker", "attacker-device", null, "attacker-fp")));

        assertEquals("refresh_token_reuse", replayed.getRevokedReason());
        assertNull(other.getRevokedAt(), "the account's other devices stay signed in");
        verify(sessionRepository).save(replayed);
        ArgumentCaptor<SecurityEvent> event = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(securityEventRepository).save(event.capture());
        assertEquals("REFRESH_TOKEN_REUSE", event.getValue().getEventType());
        assertEquals("CRITICAL", event.getValue().getSeverity());
    }

    @Test
    void refreshTokenFromOlderRotationHistoryStillTriggersReplayResponse() {
        String oldToken = "token-from-several-rotations-ago";
        String oldHash = tokenService.hashToken(oldToken);
        RefreshTokenHistory history = new RefreshTokenHistory();
        history.setTokenHash(oldHash);
        history.setSessionId("session-old");
        history.setUserId("user-1");
        history.setTenantId("tenant-a");
        AuthSession session = session("session-old", "user-1", "tenant-a");
        when(sessionRepository.lockByRefreshTokenHash(oldHash)).thenReturn(Optional.empty());
        when(sessionRepository.findByPreviousRefreshTokenHash(oldHash)).thenReturn(Optional.empty());
        when(refreshTokenHistoryRepository.findByTokenHash(oldHash)).thenReturn(Optional.of(history));
        when(sessionRepository.findBySessionIdAndTenantId("session-old", "tenant-a")).thenReturn(Optional.of(session));

        assertThrows(AuthFailure.InvalidToken.class, () -> authService.refresh(
                new RefreshRequest(oldToken, "attacker"),
                new AuthClientContext("198.51.100.9", "Attacker", "attacker", null, null)));

        assertEquals("refresh_token_reuse", session.getRevokedReason());
        verify(sessionRepository).save(session);
    }

    @Test
    void justRotatedRefreshTokenRetriedWithinGraceRotatesAgainWithoutRevoking() {
        String retriedToken = "lost-response-token";
        String retriedHash = tokenService.hashToken(retriedToken);
        OffsetDateTime rotatedAt = OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(5);
        AuthSession session = session("session-1", "user-1", "tenant-a");
        session.setPreviousRefreshTokenHash(retriedHash);
        session.setRefreshTokenHash("successor-hash");
        session.setRefreshTokenRotatedAt(rotatedAt);
        when(sessionRepository.lockByRefreshTokenHash(retriedHash)).thenReturn(Optional.empty());
        when(sessionRepository.lockByPreviousRefreshTokenHash(retriedHash)).thenReturn(Optional.of(session));
        when(userRepository.findByIdAndTenantId("user-1", "tenant-a"))
                .thenReturn(Optional.of(activeUser("user-1", "active@example.com", "secret123")));

        var response = authService.refresh(new RefreshRequest(retriedToken, "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a"));

        assertNotNull(response.refreshToken());
        assertEquals(tokenService.hashToken(response.refreshToken()), session.getRefreshTokenHash());
        assertEquals(retriedHash, session.getPreviousRefreshTokenHash());
        assertEquals(rotatedAt, session.getRefreshTokenRotatedAt());
        assertEquals(null, session.getRevokedAt());
        verify(sessionRepository).save(session);
        verify(sessionRepository, never()).saveAll(any());
        verify(securityEventRepository, never()).save(any());
        verify(refreshTokenHistoryRepository, never()).save(any());
    }

    @Test
    void justRotatedRefreshTokenRetriedAfterGraceStillRevokesThatSession() {
        String staleToken = "stale-rotated-token";
        String staleHash = tokenService.hashToken(staleToken);
        AuthSession session = session("session-1", "user-1", "tenant-a");
        session.setPreviousRefreshTokenHash(staleHash);
        session.setRefreshTokenRotatedAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(21));
        when(sessionRepository.lockByRefreshTokenHash(staleHash)).thenReturn(Optional.empty());
        when(sessionRepository.lockByPreviousRefreshTokenHash(staleHash)).thenReturn(Optional.of(session));
        when(sessionRepository.findByPreviousRefreshTokenHash(staleHash)).thenReturn(Optional.of(session));

        assertThrows(AuthFailure.InvalidToken.class, () -> authService.refresh(
                new RefreshRequest(staleToken, "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a")));

        assertEquals("refresh_token_reuse", session.getRevokedReason());
        verify(securityEventRepository).save(any(SecurityEvent.class));
    }

    @Test
    void olderRefreshTokenRevokesEvenRightAfterARotation() {
        String oldToken = "two-rotations-ago-token";
        String oldHash = tokenService.hashToken(oldToken);
        RefreshTokenHistory history = new RefreshTokenHistory();
        history.setTokenHash(oldHash);
        history.setSessionId("session-1");
        history.setTenantId("tenant-a");
        AuthSession session = session("session-1", "user-1", "tenant-a");
        session.setPreviousRefreshTokenHash("newer-previous-hash");
        session.setRefreshTokenRotatedAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        when(sessionRepository.lockByRefreshTokenHash(oldHash)).thenReturn(Optional.empty());
        when(sessionRepository.findByPreviousRefreshTokenHash(oldHash)).thenReturn(Optional.empty());
        when(refreshTokenHistoryRepository.findByTokenHash(oldHash)).thenReturn(Optional.of(history));
        when(sessionRepository.findBySessionIdAndTenantId("session-1", "tenant-a")).thenReturn(Optional.of(session));

        assertThrows(AuthFailure.InvalidToken.class, () -> authService.refresh(
                new RefreshRequest(oldToken, "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a")));

        assertEquals("refresh_token_reuse", session.getRevokedReason());
    }

    @Test
    void superAdminRoleNameWithoutWildcardPermissionDoesNotGrantAllPortals() {
        User user = activeUser("user-role-only", "role-only@example.com", "secret123");
        Role role = new Role();
        role.setName("system.super_admin");
        role.setPermissions(new java.util.LinkedHashSet<>());
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        stubLogin("role-only@example.com").thenReturn(Optional.of(user));

        AuthResponse response = authService.login(
                new LoginRequest("role-only@example.com", "secret123", "web-1", "Chrome", null, "admin", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)
        );

        // Portals follow the workspace projection of granted permissions; a role name alone opens none.
        assertEquals(List.of(), response.portals());
    }

    @Test
    void loginResponseIncludesActiveScopedRolePermissionsForFrontendRouteGuards() {
        User user = activeUser("user-scoped", "scoped@example.com", "secret123");
        Permission permission = new Permission(); permission.setName("rbac.role.read");
        Role role = new Role(); role.setName("it_operator"); role.setPermissions(new java.util.LinkedHashSet<>(List.of(permission)));
        UserRoleAssignment assignment = new UserRoleAssignment(); assignment.setRole(role);
        stubLogin("scoped@example.com").thenReturn(Optional.of(user));
        when(userRoleAssignmentRepository.findActiveForUser(eq("user-scoped"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment));

        AuthResponse response = authService.login(
                new LoginRequest("scoped@example.com", "secret123", "web-1", "Chrome", null, "lcms", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)
        );

        assertTrue(response.permissions().contains("rbac.role.read"));
    }

    @Test
    void studentLoginReturnsActiveLifecycleWithoutNextSteps() {
        User user = activeUser("user-student", "hs@example.com", "secret123");
        user.setMustChangePassword(true);
        user.setRecoveryEmailVerified(false);
        Permission permission = new Permission(); permission.setName("lms.assignment.read_self");
        Role role = new Role(); role.setName("lms.learner");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(permission, perm("student.workspace.access"))));
        UserRoleAssignment assignment = new UserRoleAssignment(); assignment.setRole(role);
        stubLogin("hs@example.com").thenReturn(Optional.of(user));
        when(userRoleAssignmentRepository.findActiveForUser(eq("user-student"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment));

        AuthResponse response = authService.login(
                new LoginRequest("hs@example.com", "secret123", "web-1", "Chrome", null, "elearning", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)
        );

        assertEquals("ACTIVE", response.user().lifecycle().status());
        assertEquals(List.of(), response.user().lifecycle().nextSteps());
    }

    @Test
    void loginAcceptsNormalizedInternalUsernameIdentifier() {
        User user = activeUser("user-username", "student@example.com", "secret123");
        user.setUsername("hs001");
        stubLogin("hs001")
                .thenReturn(Optional.of(user));

        AuthResponse response = authService.login(
                new LoginRequest(" HS001 ", "secret123", "web-1", "Chrome", "fingerprint", "elearning", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", "fingerprint")
        );

        assertEquals("student@example.com", response.user().email());
        // Once before hashing, once inside the transaction for a current row.
        verify(userRepository).findForLogin("hs001");
        verify(userRepository).findForLoginById("user-username");
    }

    @Test
    void successfulLoginAttemptIsStoredUnderTheUsersOwnTenant() {
        User user = activeUser("user-1", "tenant-user@example.com", "secret123");
        user.setTenantId("tenant-b");
        stubLogin("tenant-user@example.com").thenReturn(Optional.of(user));

        authService.login(
                new LoginRequest("tenant-user@example.com", "secret123", "web-1", "Chrome", null, "lms", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null));

        ArgumentCaptor<AuthLoginAttempt> recorded = ArgumentCaptor.forClass(AuthLoginAttempt.class);
        verify(loginAttemptRepository).save(recorded.capture());
        assertEquals("tenant-b", recorded.getValue().getTenantId());
        assertEquals("SUCCESS", recorded.getValue().getResult());
    }

    @Test
    void loginUsesRequestedPortalOnlyAsCompatibilityContextAndStillIssuesSharedSession() {
        User user = activeUser("user-lms-only", "lms-only@example.com", "secret123");
        Permission permission = new Permission();
        permission.setName("lms.classes.read");
        Role role = new Role();
        role.setName("teacher");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(permission, perm("teacher.workspace.access"))));
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        stubLogin("lms-only@example.com").thenReturn(Optional.of(user));

        AuthResponse response = authService.login(
                new LoginRequest("lms-only@example.com", "secret123", "web-1", "Chrome", null, "crm", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)
        );

        assertEquals(List.of("lms"), response.portals());
        verify(sessionRepository).save(any(AuthSession.class));
    }

    @Test
    void loginRejectsPendingLocalUser() {
        User user = activeUser("user-1", "pending@example.com", "secret123");
        user.setStatus("PENDING");
        stubLogin("pending@example.com").thenReturn(Optional.of(user));

        assertThrows(
                AuthFailure.EmailNotVerified.class,
                () -> authService.login(
                        new LoginRequest("pending@example.com", "secret123", null, null, null, "lms", false),
                        new AuthClientContext("127.0.0.1", "JUnit", null, null, null)
                )
        );
    }

    @Test
    void loginAllowsInvitedUserIntoRestrictedFirstLoginSession() {
        User user = activeUser("user-invited", "invited@example.com", "secret123");
        user.setStatus("INVITED");
        user.setMustChangePassword(true);
        stubLogin("invited@example.com").thenReturn(Optional.of(user));

        var response = authService.login(
                new LoginRequest("invited@example.com", "secret123", null, null, null, "lms", false),
                new AuthClientContext("127.0.0.1", "JUnit", null, null, null)
        );

        org.junit.jupiter.api.Assertions.assertNotNull(response.accessToken());
        org.junit.jupiter.api.Assertions.assertEquals("ACTIVE", user.getStatus());
        org.junit.jupiter.api.Assertions.assertTrue(user.getMustChangePassword());
        verify(sessionRepository).save(any(AuthSession.class));
    }

    @Test
    void loginRejectsBannedUser() {
        User user = activeUser("user-1", "banned@example.com", "secret123");
        user.setStatus("BANNED");
        stubLogin("banned@example.com").thenReturn(Optional.of(user));

        assertThrows(
                AuthFailure.AccountLocked.class,
                () -> authService.login(
                        new LoginRequest("banned@example.com", "secret123", null, null, null, "lms", false),
                        new AuthClientContext("127.0.0.1", "JUnit", null, null, null)
                )
        );
    }

    @Test
    void loginRejectsInactiveUserBeforeIssuingSession() {
        User user = activeUser("user-inactive", "inactive@example.com", "secret123");
        user.setStatus("INACTIVE");
        stubLogin("inactive@example.com").thenReturn(Optional.of(user));

        assertThrows(
                AuthFailure.AccountDisabled.class,
                () -> authService.login(
                        new LoginRequest("inactive@example.com", "secret123", null, null, null, "lms", false),
                        new AuthClientContext("127.0.0.1", "JUnit", null, null, null)
                )
        );

        verify(sessionRepository, never()).save(any(AuthSession.class));
    }

    @Test
    void wrongPasswordForDisabledOrBannedAccountIsIndistinguishableFromBadCredentials() {
        User inactive = activeUser("user-inactive", "inactive@example.com", "secret123");
        inactive.setStatus("INACTIVE");
        User banned = activeUser("user-banned", "banned@example.com", "secret123");
        banned.setStatus("BANNED");
        stubLogin("inactive@example.com").thenReturn(Optional.of(inactive));
        stubLogin("banned@example.com").thenReturn(Optional.of(banned));

        assertThrows(AuthFailure.InvalidCredentials.class, () -> authService.login(
                new LoginRequest("inactive@example.com", "wrong-password", null, null, null, "lms", false),
                new AuthClientContext("127.0.0.1", "JUnit", null, null, null)));
        assertThrows(AuthFailure.InvalidCredentials.class, () -> authService.login(
                new LoginRequest("banned@example.com", "wrong-password", null, null, null, "lms", false),
                new AuthClientContext("127.0.0.1", "JUnit", null, null, null)));
    }

    @Test
    void accountIsLockedAfterConfiguredConsecutiveWrongPasswords() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        stubLogin("active@example.com").thenReturn(Optional.of(user));
        OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        List<AuthLoginAttempt> failures = java.util.stream.IntStream.range(0, 20).mapToObj(index -> {
            AuthLoginAttempt attempt = new AuthLoginAttempt();
            attempt.setUserId("user-1");
            attempt.setResult("FAILED");
            attempt.setReason("invalid_credentials");
            attempt.setCreatedAt(now.minusSeconds(index * 5L));
            return attempt;
        }).toList();
        when(loginAttemptRepository.findSignalsByUserId(eq("user-1"), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(failures.stream().map(a -> new com.erg.ergspringboot.users.persistence.auth.LoginAttemptSignal(a.getResult(), a.getReason(), a.getCreatedAt())).toList());

        loginFlow.setAuthLoginRateLimiter(new AuthLoginRateLimiter(null, true, 2, 100, 100));
        AuthClientContext context = new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null);

        // #214: the lock is told apart from a wrong password, the same way whether the password is right or wrong.
        for (String password : List.of("secret123", "wrong-password")) {
            AuthFailure.AccountTemporarilyLocked locked = assertThrows(AuthFailure.AccountTemporarilyLocked.class,
                    () -> authService.login(
                            new LoginRequest("active@example.com", password, "web-1", "Chrome", null, "lms", false), context));
            org.assertj.core.api.Assertions.assertThat(locked.retryAfterSeconds().orElseThrow()).isBetween(290L, 300L);
        }

        verify(sessionRepository, never()).save(any(AuthSession.class));
        ArgumentCaptor<AuthLoginAttempt> recorded = ArgumentCaptor.forClass(AuthLoginAttempt.class);
        verify(loginAttemptRepository, times(2)).save(recorded.capture());
        assertEquals("account_temporarily_locked", recorded.getValue().getReason());
        // Refused attempts still use up the source address's allowance (2 here), or a lock would lift that limit.
        assertThrows(AuthFailure.TooManyAttempts.class, () -> authService.login(
                new LoginRequest("active@example.com", "wrong-password", "web-1", "Chrome", null, "lms", false), context));
    }

    @Test
    void aFewMistypedPasswordsNeverLockTheAccount() {
        // #282: a child who gets the password wrong 19 times in a row still signs in with the right one.
        User user = activeUser("user-1", "active@example.com", "secret123");
        stubLogin("active@example.com").thenReturn(Optional.of(user));
        OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        when(loginAttemptRepository.findSignalsByUserId(eq("user-1"), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(java.util.stream.IntStream.range(0, 19).mapToObj(index -> new com.erg.ergspringboot.users.persistence.auth.LoginAttemptSignal(
                        "FAILED", "invalid_credentials", now.minusSeconds(index * 5L))).toList());

        assertNotNull(authService.login(
                new LoginRequest("active@example.com", "secret123", "web-1", "Chrome", null, "lms", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)).accessToken());
    }

    @Test
    void lockoutExpiresAfterBlockDurationAndSuccessResetsTheCounter() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        stubLogin("active@example.com").thenReturn(Optional.of(user));
        OffsetDateTime old = OffsetDateTime.now(java.time.ZoneOffset.UTC).minusHours(1);
        List<AuthLoginAttempt> failures = java.util.stream.IntStream.range(0, 20).mapToObj(index -> {
            AuthLoginAttempt attempt = new AuthLoginAttempt();
            attempt.setResult("FAILED");
            attempt.setReason("invalid_credentials");
            attempt.setCreatedAt(old.minusSeconds(index * 5L));
            return attempt;
        }).toList();
        when(loginAttemptRepository.findSignalsByUserId(eq("user-1"), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(failures.stream().map(a -> new com.erg.ergspringboot.users.persistence.auth.LoginAttemptSignal(a.getResult(), a.getReason(), a.getCreatedAt())).toList());

        assertNotNull(authService.login(
                new LoginRequest("active@example.com", "secret123", "web-1", "Chrome", null, "lms", false),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)).accessToken());
    }

    @Test
    void accountRateLimitIsSharedAcrossIdentifiersOfTheSameUser() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        user.setUsername("active.user");
        when(userRepository.findForLogin(any(String.class))).thenReturn(Optional.of(user));
        when(userRepository.findForLoginById("user-1")).thenReturn(Optional.of(user));
        loginFlow.setAuthLoginRateLimiter(new AuthLoginRateLimiter(null, true, 100, 2, 100));
        AuthClientContext context = new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null);

        assertThrows(AuthFailure.InvalidCredentials.class, () -> authService.login(
                new LoginRequest("active@example.com", "bad", "web-1", "Chrome", null, "lms", false), context));
        assertThrows(AuthFailure.InvalidCredentials.class, () -> authService.login(
                new LoginRequest("ACTIVE.USER", "bad", "web-1", "Chrome", null, "lms", false), context));
        assertThrows(AuthFailure.TooManyAttempts.class, () -> authService.login(
                new LoginRequest("active.user", "bad", "web-1", "Chrome", null, "lms", false), context));
    }

    @Test
    void sameBrowserContextCanOpenLmsAndLcmsWithoutRevokingEitherPortalSession() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        Permission lmsRead = new Permission();
        lmsRead.setName("lms.classes.read");
        Permission lcmsRead = new Permission();
        lcmsRead.setName("lcms.workspace.read");
        Role role = new Role();
        role.setName("teacher");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(lmsRead, lcmsRead,
                perm("admin.workspace.access"), perm("teacher.workspace.access"))));
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        AuthSession existingLms = session("session-lms", "user-1", "erg");
        existingLms.setDeviceId("browser-1");
        existingLms.setDeviceFingerprint("fp-browser-1");
        existingLms.setDeviceName("Chrome on Windows");
        existingLms.setUserAgent("Mozilla Chrome");
        existingLms.setIpAddress("10.0.0.1");
        existingLms.setPortal("lms");
        stubLogin("active@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull("user-1", "erg"))
                .thenReturn(List.of(existingLms));

        AuthResponse response = assertDoesNotThrow(() -> authService.login(
                new LoginRequest("active@example.com", "secret123", "browser-1", "Chrome on Windows", "fp-browser-1", "lcms", false),
                new AuthClientContext("10.0.0.1", "Mozilla Chrome", "browser-1", "Chrome on Windows", "fp-browser-1")
        ));

        assertNotNull(response.accessToken());
        assertEquals(List.of("lcms", "lms"), response.portals());
        assertEquals(null, existingLms.getRevokedReason());
        verify(sessionRepository, never()).saveAll(any());
    }

    @Test
    void ipChangeAloneDoesNotRevokeTheKnownBrowserContext() {
        User user = activeUser("user-ip-change", "ip-change@example.com", "secret123");
        AuthSession existing = session("session-lms", user.getId(), "erg");
        existing.setDeviceId("browser-1");
        existing.setDeviceFingerprint("fp-browser-1");
        existing.setDeviceName("Chrome on Windows");
        existing.setUserAgent("Mozilla Chrome");
        existing.setIpAddress("10.0.0.1");
        stubLogin("ip-change@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), "erg"))
                .thenReturn(List.of(existing));

        AuthResponse response = assertDoesNotThrow(() -> authService.login(
                new LoginRequest("ip-change@example.com", "secret123", "browser-1", "Chrome on Windows", "fp-browser-1", "lcms", false),
                new AuthClientContext("10.0.0.2", "Mozilla Chrome", "browser-1", "Chrome on Windows", "fp-browser-1")
        ));

        assertNotNull(response.accessToken());
        assertEquals(null, existing.getRevokedReason());
        verify(sessionRepository, never()).saveAll(any());
    }

    @Test
    void loginOnANewDeviceKeepsTheSessionsOfTheOtherDevices() {
        // BUG-057: a teacher signing in on the school PC must not sign out their phone.
        User user = activeUser("user-new-context", "new-context@example.com", "secret123");
        AuthSession phone = deviceSession("session-phone", user.getId(), "phone-1", OffsetDateTime.now(ZoneOffset.UTC));
        stubLogin("new-context@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), "erg")).thenReturn(List.of(phone));
        ApplicationEventPublisher events = org.mockito.Mockito.mock(ApplicationEventPublisher.class);
        loginFlow.setEventPublisher(events);

        AuthResponse response = assertDoesNotThrow(() -> authService.login(
                new LoginRequest("new-context@example.com", "secret123", "pc-1", "Chrome on Windows", "fp-pc", "lms", false),
                new AuthClientContext("10.0.0.2", "Mozilla Chrome", "pc-1", "Chrome on Windows", "fp-pc")
        ));

        assertNotNull(response.accessToken());
        assertEquals(null, phone.getRevokedAt());
        verify(sessionRepository, never()).saveAll(any());
        ArgumentCaptor<SecurityEvent> event = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(securityEventRepository).save(event.capture());
        assertEquals("NEW_DEVICE_SIGN_IN", event.getValue().getEventType());
        ArgumentCaptor<NewDeviceSignedIn> published = ArgumentCaptor.forClass(NewDeviceSignedIn.class);
        verify(events).publishEvent(published.capture());
        assertEquals("Chrome on Windows", published.getValue().deviceName());
        assertEquals(user.getId(), published.getValue().userId());
    }

    @Test
    void staffSixthDeviceSignsOutOnlyTheLeastRecentlyUsedDevice() {
        User user = activeUser("user-staff", "staff@example.com", "secret123");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<AuthSession> devices = new java.util.ArrayList<>();
        for (int i = 1; i <= 5; i++) devices.add(deviceSession("session-" + i, user.getId(), "device-" + i, now.minusHours(i)));
        stubLogin("staff@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), "erg")).thenReturn(devices);

        assertDoesNotThrow(() -> authService.login(
                new LoginRequest("staff@example.com", "secret123", "device-6", "Safari on iPhone", null, "lms", false),
                new AuthClientContext("10.0.0.2", "Mozilla Safari", "device-6", "Safari on iPhone", null)
        ));

        assertEquals("device_limit", devices.get(4).getRevokedReason());
        devices.subList(0, 4).forEach(kept -> assertEquals(null, kept.getRevokedAt()));
    }

    @Test
    void studentFifthDeviceIsRefusedAndWaitsForTeacherApproval() {
        User user = studentUser("student-limit", "hs-limit@example.com");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<AuthSession> devices = new java.util.ArrayList<>();
        for (int i = 1; i <= 4; i++) devices.add(deviceSession("session-" + i, user.getId(), "device-" + i, now.minusMinutes(i)));
        stubLogin("hs-limit@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), "erg")).thenReturn(devices);
        AuthDeviceApprovalRepository approvals = org.mockito.Mockito.mock(AuthDeviceApprovalRepository.class);
        loginFlow.setDeviceApprovalRepository(approvals);

        AuthFailure.DeviceLimitExceeded refused = assertThrows(AuthFailure.DeviceLimitExceeded.class, () -> authService.login(
                new LoginRequest("hs-limit@example.com", "secret123", "device-5", "Chrome on Android", null, "elearning", false),
                new AuthClientContext("10.0.0.2", "Mozilla Chrome", "device-5", "Chrome on Android", null)
        ));

        assertTrue(refused.getMessage().contains("4 thiết bị"));
        devices.forEach(kept -> assertEquals(null, kept.getRevokedAt()));
        verify(sessionRepository, never()).save(any(AuthSession.class));
        ArgumentCaptor<AuthDeviceApproval> pending = ArgumentCaptor.forClass(AuthDeviceApproval.class);
        verify(approvals).save(pending.capture());
        assertEquals(AuthDeviceApproval.PENDING, pending.getValue().getStatus());
        assertEquals("device-5", pending.getValue().getDeviceId());
        assertEquals("Chrome on Android", pending.getValue().getDeviceName());
    }

    @Test
    void studentDeviceIdleForTwoHoursFreesItsSlot() {
        User user = studentUser("student-idle", "hs-idle@example.com");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<AuthSession> devices = new java.util.ArrayList<>();
        for (int i = 1; i <= 3; i++) devices.add(deviceSession("session-" + i, user.getId(), "device-" + i, now.minusMinutes(i)));
        AuthSession idle = deviceSession("session-idle", user.getId(), "device-idle", now.minusHours(3));
        devices.add(idle);
        stubLogin("hs-idle@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), "erg")).thenReturn(devices);

        assertDoesNotThrow(() -> authService.login(
                new LoginRequest("hs-idle@example.com", "secret123", "device-5", "Chrome on Android", null, "elearning", false),
                new AuthClientContext("10.0.0.2", "Mozilla Chrome", "device-5", "Chrome on Android", null)
        ));

        assertEquals("device_idle", idle.getRevokedReason());
        devices.subList(0, 3).forEach(kept -> assertEquals(null, kept.getRevokedAt()));
    }

    @Test
    void studentDeviceApprovedByTheTeacherIsAdmittedOnce() {
        User user = studentUser("student-approved", "hs-approved@example.com");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<AuthSession> devices = new java.util.ArrayList<>();
        for (int i = 1; i <= 4; i++) devices.add(deviceSession("session-" + i, user.getId(), "device-" + i, now.minusMinutes(i)));
        stubLogin("hs-approved@example.com").thenReturn(Optional.of(user));
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), "erg")).thenReturn(devices);
        AuthDeviceApproval approval = new AuthDeviceApproval();
        approval.setStatus(AuthDeviceApproval.APPROVED);
        approval.setDeviceId("device-5");
        AuthDeviceApprovalRepository approvals = org.mockito.Mockito.mock(AuthDeviceApprovalRepository.class);
        when(approvals.findByTenantIdAndUserIdAndDeviceId("erg", user.getId(), "device-5")).thenReturn(Optional.of(approval));
        loginFlow.setDeviceApprovalRepository(approvals);

        assertDoesNotThrow(() -> authService.login(
                new LoginRequest("hs-approved@example.com", "secret123", "device-5", "Chrome on Android", null, "elearning", false),
                new AuthClientContext("10.0.0.2", "Mozilla Chrome", "device-5", "Chrome on Android", null)
        ));

        verify(approvals).delete(approval);
        devices.forEach(kept -> assertEquals(null, kept.getRevokedAt()));
    }

    @Test
    void logoutOthersKeepsOnlyTheCurrentDevice() {
        AuthSession current = session("session-1", "user-1", "erg");
        AuthSession other = session("session-2", "user-1", "erg");
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull("user-1", "erg"))
                .thenReturn(List.of(current, other));

        int revoked = authService.logoutOthers("user-1", "erg", "session-1");

        assertEquals(1, revoked);
        assertEquals(null, current.getRevokedAt());
        assertEquals("logout_others", other.getRevokedReason());
    }

    private AuthSession deviceSession(String sessionId, String userId, String deviceId, OffsetDateTime lastActiveAt) {
        AuthSession session = session(sessionId, userId, "erg");
        session.setDeviceId(deviceId);
        session.setLastActiveAt(lastActiveAt);
        return session;
    }

    private User studentUser(String id, String email) {
        User user = activeUser(id, email, "secret123");
        Role role = new Role();
        role.setName("student");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(perm("student.workspace.access"))));
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        return user;
    }

    @Test
    void repeatedFailedLoginDoesNotBlockUserOrRevokeSessions() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        AuthSession existingWeb = session("session-1", "user-1", "erg");
        stubLogin("active@example.com").thenReturn(Optional.of(user));
        when(loginAttemptRepository.countByAttemptedEmailIgnoreCaseAndResultInAndCreatedAtAfter(eq("active@example.com"), any(), any()))
                .thenReturn(5L);
        when(loginAttemptRepository.countByIpAddressAndResultInAndCreatedAtAfter(eq("127.0.0.1"), any(), any()))
                .thenReturn(1L);
        assertThrows(
                AuthFailure.InvalidCredentials.class,
                () -> authService.login(
                        new LoginRequest("active@example.com", "bad-password", "web-1", "Chrome", null, "lms", false),
                        new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)
                )
        );

        assertEquals("ACTIVE", user.getStatus());
        assertEquals(null, existingWeb.getRevokedReason());
        verify(userRepository, never()).save(user);
        verify(sessionRepository, never()).saveAll(any());
    }

    @Test
    void invalidCredentialsDelegateToIndependentFailureTransaction() {
        User user = activeUser("user-1", "active@example.com", "secret123");
        stubLogin("active@example.com").thenReturn(Optional.of(user));
        loginFlow.setLoginFailureEnforcementService(loginFailureEnforcementService);
        AuthClientContext context = new AuthClientContext(
                "127.0.0.1", "JUnit", "web-1", "Chrome", "fingerprint");

        assertThrows(
                AuthFailure.InvalidCredentials.class,
                () -> authService.login(
                        new LoginRequest("active@example.com", "bad-password", "web-1", "Chrome", null, "lms", false),
                        context
                )
        );

        verify(loginFailureEnforcementService)
                .recordInvalidCredentials(user, "active@example.com", context, "lms");
        verify(loginAttemptRepository, never()).save(any(AuthLoginAttempt.class));
        verify(userRepository, never()).lockIdForSessionMutation(any(String.class));
    }

    @Test
    void concurrentLoginLockTimeoutReturnsControlledLoginInProgressError() {
        User user = activeUser("user-lock", "lock@example.com", "secret123");
        stubLogin("lock@example.com").thenReturn(Optional.of(user));
        when(userRepository.lockIdForSessionMutation("user-lock"))
                .thenThrow(new QueryTimeoutException("login lock timed out"));

        assertThrows(
                AuthFailure.LoginInProgress.class,
                () -> authService.login(
                        new LoginRequest("lock@example.com", "secret123", "web-1", "Chrome", null, "lms", false),
                        new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null)
                )
        );

        verify(sessionRepository, never()).save(any(AuthSession.class));
    }

    @Test
    void logoutRevokesCurrentSession() {
        AuthSession session = session("session-1", "user-1", "erg");
        when(sessionRepository.findBySessionIdAndUserIdAndTenantId("session-1", "user-1", "erg"))
                .thenReturn(Optional.of(session));

        authService.logout("user-1", "erg", "session-1");

        assertNotNull(session.getRevokedAt());
        assertEquals("logout", session.getRevokedReason());
        verify(sessionRepository).save(session);
    }

    @Test
    void logoutAllRevokesEveryActiveSessionForTheAccount() {
        AuthSession first = session("session-1", "user-1", "erg");
        AuthSession second = session("session-2", "user-1", "erg");
        when(sessionRepository.findByUserIdAndTenantIdAndRevokedAtIsNull("user-1", "erg"))
                .thenReturn(List.of(first, second));

        int revoked = authService.logoutAll("user-1", "erg");

        assertEquals(2, revoked);
        assertEquals("logout_all", first.getRevokedReason());
        assertEquals("logout_all", second.getRevokedReason());
        verify(sessionRepository).saveAll(List.of(first, second));
    }

    @Test
    void listLoginAttemptsMapsUserHistoryNewestFirst() {
        AuthLoginAttempt attempt = loginAttempt("attempt-1", "user-1", "active@example.com", "FAILED");
        when(loginAttemptRepository.findByUserIdOrderByCreatedAtDesc(
                eq("user-1"), any(org.springframework.data.domain.Pageable.class))).thenReturn(List.of(attempt));

        List<LoginAttemptResponse> response = authService.loginAttempts("user-1", null);

        assertEquals(1, response.size());
        assertEquals("attempt-1", response.getFirst().id());
        assertEquals("active@example.com", response.getFirst().attemptedEmail());
        assertEquals("FAILED", response.getFirst().result());
    }

    @Test
    void ipSecurityStatusCountsFailedAttemptsForIpAndEmail() {
        when(loginAttemptRepository.countByIpAddressAndResultIn(eq("10.0.0.1"), any())).thenReturn(1L);
        AuthLoginAttempt ownTenant = failedAttempt("erg");
        AuthLoginAttempt otherTenant = failedAttempt("tenant-b");
        when(loginAttemptRepository.findByAttemptedEmailIgnoreCaseOrderByCreatedAtDesc(
                eq("active@example.com"), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of(ownTenant, otherTenant));
        authenticate(List.of("operations.manage"));

        IpSecurityStatusResponse response = authService.ipSecurityStatus(
                "active@example.com",
                new AuthClientContext("10.0.0.1", "JUnit", "web-1", "Chrome", "fingerprint")
        );

        assertEquals("10.0.0.1", response.ip());
        assertFalse(response.blocked());
        assertFalse(response.allowlisted());
        assertEquals(1L, response.failedAttemptsIp());
        assertEquals(1L, response.failedAttemptsEmail());
        assertEquals(5, response.threshold());
    }

    @Test
    void ipSecurityStatusForAnotherEmailRequiresOperationsPermission() {
        authenticate(List.of("lms.class.read"));

        assertThrows(com.erg.ergspringboot.exception.ForbiddenException.class, () -> authService.ipSecurityStatus(
                "admin@example.com", new AuthClientContext("10.0.0.1", "JUnit", null, null, null)));
        assertNotNull(authService.ipSecurityStatus(null, new AuthClientContext("10.0.0.1", "JUnit", null, null, null)));
    }

    @Test
    void rememberedStudentLoginGetsThirtyDaySession() {
        AuthSession session = loginStudent(true);

        assertEquals(Duration.ofDays(30), Duration.between(session.getCreatedAt(), session.getExpiresAt()));
        assertTrue(session.isRememberMe());
    }

    @Test
    void studentLoginWithoutRememberMeKeepsTwelveHourSession() {
        AuthSession session = loginStudent(false);

        assertEquals(Duration.ofHours(12), Duration.between(session.getLastActiveAt(), session.getExpiresAt()));
    }

    @Test
    void refreshSlidesRememberedStudentSessionThirtyDaysAhead() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AuthSession session = refreshableSession(now.minusDays(10), now.minusDays(10).plusDays(30));

        refreshStudent(session);

        assertTrue(Duration.between(now.plusDays(30), session.getExpiresAt()).abs().toMinutes() < 1);
    }

    @Test
    void refreshNeverExtendsRememberedSessionPastNinetyDaysFromLogin() {
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(80);
        AuthSession session = refreshableSession(createdAt, createdAt.plusDays(85));

        refreshStudent(session);

        assertEquals(createdAt.plusDays(90), session.getExpiresAt());
    }

    @Test
    void refreshDoesNotExtendSessionThatWasNotRemembered() {
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).minusHours(1);
        AuthSession session = refreshableSession(createdAt, createdAt.plusHours(12));

        refreshStudent(session);

        assertEquals(createdAt.plusHours(12), session.getExpiresAt());
    }

    @Test
    void rememberedSessionPastItsNinetyDayLimitCannotRefresh() {
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(90).minusMinutes(1);
        AuthSession session = refreshableSession(createdAt, createdAt.plusDays(90));

        assertThrows(AuthFailure.InvalidToken.class, () -> authService.refresh(
                new RefreshRequest("student-refresh", "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a")));
        assertEquals(createdAt.plusDays(90), session.getExpiresAt());
    }

    @Test
    void rememberedStudentSessionIsNotMarkedStaff() {
        assertFalse(loginStudent(true).isRememberStaff());
    }

    @Test
    void staffLoginWithoutRememberMeKeepsEightHourSession() {
        AuthSession session = loginStaff(false);

        assertEquals(Duration.ofHours(8), Duration.between(session.getLastActiveAt(), session.getExpiresAt()));
        assertFalse(session.isRememberMe());
        assertFalse(session.isRememberStaff());
    }

    @Test
    void refreshSlidesRememberedStaffSessionSevenDaysAhead() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AuthSession session = refreshableSession(now.minusDays(3), now.minusDays(3).plusDays(7));
        session.setRememberStaff(true);

        refreshStudent(session);

        assertTrue(Duration.between(now.plusDays(7), session.getExpiresAt()).abs().toMinutes() < 1);
    }

    @Test
    void refreshNeverExtendsRememberedStaffSessionPastThirtyDaysFromLogin() {
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(26);
        AuthSession session = refreshableSession(createdAt, createdAt.plusDays(29));
        session.setRememberStaff(true);

        refreshStudent(session);

        assertEquals(createdAt.plusDays(30), session.getExpiresAt());
    }

    private AuthSession loginStaff(boolean rememberMe) {
        User user = activeUser("admin-1", "admin@example.com", "secret123");
        Role role = new Role();
        role.setName("admin");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(perm("admin.workspace.access"))));
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        stubLogin("admin@example.com").thenReturn(Optional.of(user));

        authService.login(
                new LoginRequest("admin@example.com", "secret123", "web-1", "Chrome", null, "lms", rememberMe),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null));

        ArgumentCaptor<AuthSession> saved = ArgumentCaptor.forClass(AuthSession.class);
        verify(sessionRepository).save(saved.capture());
        return saved.getValue();
    }

    private static Permission perm(String name) {
        Permission permission = new Permission();
        permission.setName(name);
        return permission;
    }

    private AuthSession loginStudent(boolean rememberMe) {
        User user = activeUser("student-1", "hs001@example.com", "secret123");
        Role role = new Role();
        role.setName("student");
        role.setPermissions(new java.util.LinkedHashSet<>(List.of(perm("student.workspace.access"))));
        user.setRoles(new java.util.LinkedHashSet<>(List.of(role)));
        stubLogin("hs001@example.com").thenReturn(Optional.of(user));

        AuthResponse response = authService.login(
                new LoginRequest("hs001@example.com", "secret123", "web-1", "Chrome", null, "elearning", rememberMe),
                new AuthClientContext("127.0.0.1", "JUnit", "web-1", "Chrome", null));

        assertEquals(List.of("elearning"), response.portals());
        ArgumentCaptor<AuthSession> saved = ArgumentCaptor.forClass(AuthSession.class);
        verify(sessionRepository).save(saved.capture());
        return saved.getValue();
    }

    private AuthSession refreshableSession(OffsetDateTime createdAt, OffsetDateTime expiresAt) {
        AuthSession session = session("session-s", "student-1", "erg");
        session.setRefreshTokenHash(tokenService.hashToken("student-refresh"));
        session.setCreatedAt(createdAt);
        session.setExpiresAt(expiresAt);
        // The tests that build a session living longer than a day are the remembered ones.
        session.setRememberMe(Duration.between(createdAt, expiresAt).toDays() >= 1);
        lenient().when(sessionRepository.lockByRefreshTokenHash(session.getRefreshTokenHash()))
                .thenReturn(Optional.of(session));
        lenient().when(sessionRepository.findByPreviousRefreshTokenHash(any(String.class)))
                .thenReturn(Optional.empty());
        lenient().when(userRepository.findByIdAndTenantId("student-1", "erg"))
                .thenReturn(Optional.of(activeUser("student-1", "hs001@example.com", "secret123")));
        return session;
    }

    private void refreshStudent(AuthSession session) {
        authService.refresh(new RefreshRequest("student-refresh", "device-a"),
                new AuthClientContext("203.0.113.1", "JUnit", "device-a", null, "fp-a"));
        verify(sessionRepository).save(session);
    }

    @org.junit.jupiter.api.AfterEach
    void clearSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    private void authenticate(List<String> permissions) {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        new com.erg.ergspringboot.platform.security.ErgPrincipal("ops-1", "s-1", "erg",
                                List.of("staff"), permissions, List.of(), List.of(), "staff", "user", java.util.Map.of()),
                        null, List.of()));
    }

    private AuthLoginAttempt failedAttempt(String tenantId) {
        AuthLoginAttempt attempt = new AuthLoginAttempt();
        attempt.setTenantId(tenantId);
        attempt.setResult("FAILED");
        attempt.setCreatedAt(OffsetDateTime.now(java.time.ZoneOffset.UTC).minusDays(1));
        return attempt;
    }

    /** Stubs the identifier lookup before the transaction and the by-id re-read inside it. */
    private LoginStub stubLogin(String identifier) {
        return found -> {
            when(userRepository.findForLogin(identifier)).thenReturn(found);
            found.ifPresent(user -> when(userRepository.findForLoginById(user.getId())).thenReturn(found));
        };
    }

    private interface LoginStub {
        void thenReturn(Optional<User> found);
    }

    private User activeUser(String id, String email, String rawPassword) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setPasswordHash(passwordService.hash(rawPassword));
        user.setFullName("Active User");
        user.setStatus("ACTIVE");
        user.setProvider("local");
        user.setAccountType("erg");
        user.setTenantId("erg");
        user.setIsProfileCompleted(false);
        user.setLoginCount(0L);
        return user;
    }

    private AuthSession session(String sessionId, String userId, String tenantId) {
        AuthSession session = new AuthSession();
        session.setId("id-" + sessionId);
        session.setSessionId(sessionId);
        session.setUserId(userId);
        session.setTenantId(tenantId);
        session.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));
        return session;
    }

    private AuthLoginAttempt loginAttempt(String id, String userId, String email, String result) {
        AuthLoginAttempt attempt = new AuthLoginAttempt();
        attempt.setId(id);
        attempt.setTenantId("erg");
        attempt.setUserId(userId);
        attempt.setAttemptedEmail(email);
        attempt.setIpAddress("127.0.0.1");
        attempt.setCountryCode("VN");
        attempt.setCountryName("Vietnam");
        attempt.setContinentCode("AS");
        attempt.setUserAgent("JUnit");
        attempt.setDeviceId("web-1");
        attempt.setDeviceName("Chrome");
        attempt.setResult(result);
        attempt.setReason("bad_password");
        attempt.setCreatedAt(OffsetDateTime.parse("2026-05-20T00:00:00Z"));
        return attempt;
    }
}

