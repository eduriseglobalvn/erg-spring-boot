package com.erg.ergspringboot.auth.internal.login;

import com.erg.ergspringboot.platform.security.WorkspaceCapabilityMapper;
import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.response.auth.AuthResponses.AuthResponse;
import com.erg.ergspringboot.exception.auth.AuthFailure;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.auth.AuthDeviceApproval;
import com.erg.ergspringboot.users.persistence.auth.AuthDeviceApprovalRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.SecurityEvent;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.platform.security.EffectiveGrants;
import com.erg.ergspringboot.platform.security.EffectivePermissionResolver;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.auth.SecurityEventRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.auth.AuthTokenService;
import com.erg.ergspringboot.auth.NewDeviceSignedIn;
import com.erg.ergspringboot.auth.internal.session.RememberedSession;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;

/**
 * Issues the session and tokens for a verified login. Owns the serialized session mutation and the
 * per-account device limit: a device is the client's stable device id, so a new login never signs out
 * the account's other devices unless the limit is reached (BUG-056/057).
 * Runs inside the caller's transaction; it is not a Spring bean and adds no proxy boundary.
 */
final class SessionIssuer {
    private static final String DEFAULT_TENANT = "erg";
    private static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);
    private static final Duration PRIVILEGED_SESSION_TTL = Duration.ofHours(8);
    private static final Duration STANDARD_SESSION_TTL = Duration.ofHours(12);

    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final AuthTokenService tokens;
    private final LoginAttemptRecorder attemptRecorder;
    private SecurityEventRepository securityEvents;
    private UserRoleAssignmentRepository roleAssignments;
    private EffectiveGrants effectiveGrants;

    private AuthDeviceApprovalRepository deviceApprovals;
    private ApplicationEventPublisher events;
    private int studentDeviceLimit = 4;
    private int staffDeviceLimit = 5;
    private Duration deviceIdleTimeout = Duration.ofHours(2);

    SessionIssuer(
            UserRepository users,
            AuthSessionRepository sessions,
            AuthTokenService tokens,
            LoginAttemptRecorder attemptRecorder) {
        this.users = users;
        this.sessions = sessions;
        this.tokens = tokens;
        this.attemptRecorder = attemptRecorder;
    }

    void setSecurityEventRepository(SecurityEventRepository securityEvents) {
        this.securityEvents = securityEvents;
    }

    void setUserRoleAssignmentRepository(UserRoleAssignmentRepository roleAssignments) {
        this.roleAssignments = roleAssignments;
    }

    void setEffectiveGrants(EffectiveGrants effectiveGrants) {
        this.effectiveGrants = effectiveGrants;
    }

    void setDeviceApprovalRepository(AuthDeviceApprovalRepository deviceApprovals) {
        this.deviceApprovals = deviceApprovals;
    }

    void setEventPublisher(ApplicationEventPublisher events) {
        this.events = events;
    }

    void setDeviceLimits(int studentDeviceLimit, int staffDeviceLimit, Duration deviceIdleTimeout) {
        this.studentDeviceLimit = studentDeviceLimit;
        this.staffDeviceLimit = staffDeviceLimit;
        this.deviceIdleTimeout = deviceIdleTimeout;
    }

    AuthResponse issueTokens(
            User user, AuthClientContext context, String loginProvider, String portal, boolean rememberMe) {
        return issue(user, context, loginProvider, portal, rememberMe, false);
    }

    /**
     * A staff member's session as a class's hidden test student ("Xem như học sinh"). No password was typed, so it
     * is not a login: no device limit, no login attempt, no login count.
     */
    AuthResponse issuePreviewTokens(User user, AuthClientContext context) {
        return issue(user, context, "staff_preview", "elearning", false, true);
    }

    /**
     * A system administrator's session inside this account ("Vào hộ tài khoản"). Not a login of the account: no device
     * limit, no login attempt, no login count. The caller has checked who asks and whom they enter.
     */
    AuthResponse issueEnteredTokens(User user, AuthClientContext context) {
        return issue(user, context, "staff_enter", "lms", false, true);
    }

    private AuthResponse issue(User user, AuthClientContext context, String loginProvider, String portal,
                               boolean rememberMe, boolean preview) {
        List<UserRoleAssignment> assignments = activeAssignments(user);
        List<String> permissions = grants().resolve(user, assignments).granted();
        boolean studentOnly = grants().isStudentOnly(user, assignments);
        // The requested portal is a compatibility/audit hint only. Shared Auth must issue one
        // session before workspace selection; authorization is evaluated later from the verified
        // server-side grants, never from a hostname, query parameter, or login hint.
        // Same projection as the session bootstrap: a learner's lms.* grants stay in the student workspace, not "lms".
        List<String> portals = WorkspaceCapabilityMapper.legacyPortalsFor(
                List.of(), LoginResponseMapper.roles(user.getRoles()), permissions);
        String accessToken = tokens.newToken();
        String refreshToken = tokens.newToken();
        OffsetDateTime now = now();
        String tenantId = firstNonBlank(user.getTenantId(), DEFAULT_TENANT);
        lockUserForSessionMutation(user.getId());
        List<AuthSession> activeSessions = activeAccountSessions(user.getId(), tenantId);
        SessionPlatform platform = sessionPlatform(context.deviceId(), context.deviceName(), context.userAgent());
        String deviceId = firstNonBlank(context.deviceId(), "web");
        String deviceName = firstNonBlank(context.deviceName(), "Browser");
        Map<String, List<AuthSession>> otherDevices = devicesOtherThan(activeSessions, deviceId);
        // The same device signing in again keeps its slot; only a new device counts against the limit.
        boolean knownDevice = otherDevices.values().stream().mapToInt(List::size).sum() < activeSessions.size();
        if (preview) {
            // a teacher previewing the class, not a student device
        } else if (!knownDevice && studentOnly) {
            admitStudentDevice(user, tenantId, deviceId, deviceName, otherDevices, now);
        } else if (!knownDevice) {
            admitStaffDevice(user, tenantId, deviceId, deviceName, context, portal, otherDevices, now);
        }

        AuthSession session = new AuthSession();
        session.setId(IdGenerator.newId());
        session.setUserId(user.getId());
        session.setSessionId(IdGenerator.newId());
        session.setDeviceId(deviceId);
        session.setDeviceName(deviceName);
        session.setPlatform(platform.name());
        session.setDeviceFingerprint(trimToNull(context.deviceFingerprint()));
        session.setPortal(portal);
        session.setIpAddress(context.ipAddress());
        session.setUserAgent(context.userAgent());
        session.setAccessTokenHash(tokens.hashToken(accessToken));
        session.setRefreshTokenHash(tokens.hashToken(refreshToken));
        session.setTenantId(tenantId);
        session.setLastActiveAt(now);
        // createdAt anchors the remembered session's 90-day limit, so it must equal the issue time.
        session.setCreatedAt(now);
        session.setRememberMe(rememberMe);
        session.setRememberStaff(rememberMe && !RememberedSession.isStudent(portals));
        session.setExpiresAt(now.plus(rememberMe ? RememberedSession.slidingTtl(session) : sessionTtl(permissions)));
        session.setAccessTokenExpiresAt(now.plus(ACCESS_TOKEN_TTL));
        sessions.save(session);
        if (!preview) {
            attemptRecorder.recordLoginAttempt(
                    user.getId(), tenantId, user.getEmail(), context, portal, "SUCCESS", "login_success");
            user.setLastLoginProvider(loginProvider);
            user.setLastLoginAt(now);
            user.setLoginCount(user.getLoginCount() == null ? 1L : user.getLoginCount() + 1);
            users.save(user);
        }

        return new AuthResponse(
                LoginResponseMapper.profile(user, studentOnly), accessToken, refreshToken, ACCESS_TOKEN_TTL.toSeconds(),
                "Bearer", LoginResponseMapper.sessionResponse(session), permissions, portals,
                firstNonBlank(user.getAccountType(), "erg"), "user",
                // the frontend opens workspaces from this claim only, so the login response must carry it
                WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                        EffectivePermissionResolver.roleNames(user, assignments), permissions, List.of()));
    }

    private void lockUserForSessionMutation(String userId) {
        try {
            if (users.lockIdForSessionMutation(userId).isEmpty()) {
                throw new AuthFailure.InvalidCredentials();
            }
        } catch (QueryTimeoutException | PessimisticLockingFailureException exception) {
            throw new AuthFailure.LoginInProgress();
        }
    }

    private List<UserRoleAssignment> activeAssignments(User user) {
        return grants().of(user.getId(), firstNonBlank(user.getTenantId(), DEFAULT_TENANT), now());
    }

    private EffectiveGrants grants() {
        return effectiveGrants == null ? new EffectiveGrants(roleAssignments) : effectiveGrants;
    }

    static Duration sessionTtl(List<String> permissions) {
        boolean privileged = permissions.contains("admin.workspace.access") || permissions.contains("*");
        return privileged ? PRIVILEGED_SESSION_TTL : STANDARD_SESSION_TTL;
    }

    private void recordSecurityEvent(
            User user, AuthClientContext context, String portal,
            String eventType, String severity, String reason) {
        if (securityEvents == null) {
            return;
        }
        SecurityEvent event = new SecurityEvent();
        event.setId(IdGenerator.newId());
        event.setTenantId(firstNonBlank(user.getTenantId(), DEFAULT_TENANT));
        event.setUserId(user.getId());
        event.setEventType(eventType);
        event.setSeverity(severity);
        event.setPortal(portal);
        event.setDeviceId(context.deviceId());
        event.setIpAddress(context.ipAddress());
        event.setReason(reason);
        event.setPlatform(sessionPlatform(
                context.deviceId(), context.deviceName(), context.userAgent()).name());
        event.setResult("SUCCESS");
        event.setMetadata(Map.of(
                "deviceName", firstNonBlank(context.deviceName(), "Browser"),
                "portal", portal));
        event.setOccurredAt(now());
        securityEvents.save(event);
    }

    /**
     * A student keeps up to {@code studentDeviceLimit} devices. A device that has not refreshed for
     * {@code deviceIdleTimeout} gives its slot up; past the limit only a device the class teacher approved gets in.
     */
    private void admitStudentDevice(User user, String tenantId, String deviceId, String deviceName,
            Map<String, List<AuthSession>> otherDevices, OffsetDateTime now) {
        if (otherDevices.size() < studentDeviceLimit) {
            return;
        }
        OffsetDateTime idleBefore = now.minus(deviceIdleTimeout);
        List<List<AuthSession>> idle = otherDevices.values().stream()
                .filter(device -> lastActive(device).isBefore(idleBefore)).toList();
        idle.forEach(device -> revokeSessions(device, now, "device_idle"));
        if (otherDevices.size() - idle.size() < studentDeviceLimit) {
            return;
        }
        AuthDeviceApproval approval = deviceApprovals == null ? null : deviceApprovals
                .findByTenantIdAndUserIdAndDeviceId(tenantId, user.getId(), deviceId)
                .filter(found -> AuthDeviceApproval.APPROVED.equals(found.getStatus()))
                .orElse(null);
        if (approval == null) {
            throw new AuthFailure.DeviceLimitExceeded(studentDeviceLimit, tenantId, user.getId(), deviceId, deviceName);
        }
        deviceApprovals.delete(approval);
    }

    /** Staff keep up to {@code staffDeviceLimit} devices; one more signs out the least recently used. */
    private void admitStaffDevice(User user, String tenantId, String deviceId, String deviceName,
            AuthClientContext context, String portal, Map<String, List<AuthSession>> otherDevices, OffsetDateTime now) {
        List<List<AuthSession>> byRecency = otherDevices.values().stream()
                .sorted(Comparator.comparing(this::lastActive)).toList();
        for (int i = 0; i <= byRecency.size() - staffDeviceLimit; i++) {
            revokeSessions(byRecency.get(i), now, "device_limit");
        }
        boolean usedBefore = sessions.findTop50ByUserIdAndTenantIdOrderByLastActiveAtDesc(user.getId(), tenantId)
                .stream().anyMatch(session -> deviceId.equals(deviceOf(session)));
        if (usedBefore) {
            return;
        }
        recordSecurityEvent(user, context, portal, "NEW_DEVICE_SIGN_IN", "LOW", "signed in on a new device");
        if (events != null) {
            events.publishEvent(new NewDeviceSignedIn(IdGenerator.newId(), tenantId, user.getId(), deviceName,
                    context.ipAddress(), now));
        }
    }

    private Map<String, List<AuthSession>> devicesOtherThan(List<AuthSession> activeSessions, String deviceId) {
        Map<String, List<AuthSession>> devices = new LinkedHashMap<>();
        activeSessions.stream().filter(session -> !deviceId.equals(deviceOf(session)))
                .forEach(session -> devices.computeIfAbsent(deviceOf(session), key -> new java.util.ArrayList<>())
                        .add(session));
        return devices;
    }

    private String deviceOf(AuthSession session) {
        return firstNonBlank(session.getDeviceId(), "web");
    }

    private OffsetDateTime lastActive(List<AuthSession> device) {
        return device.stream().map(session -> firstNonNull(session.getLastActiveAt(), session.getCreatedAt()))
                .filter(java.util.Objects::nonNull).max(Comparator.naturalOrder())
                .orElse(OffsetDateTime.MIN);
    }

    private static OffsetDateTime firstNonNull(OffsetDateTime value, OffsetDateTime fallback) {
        return value != null ? value : fallback;
    }

    private SessionPlatform sessionPlatform(String deviceId, String deviceName, String userAgent) {
        String value = String.join(" ", firstNonBlank(deviceId, ""),
                firstNonBlank(deviceName, ""), firstNonBlank(userAgent, ""))
                .toLowerCase(Locale.ROOT);
        return value.matches(".*(mobile|android|iphone|ipad|tablet|pwa).*\\b.*")
                ? SessionPlatform.WEB_MOBILE : SessionPlatform.WEB_DESKTOP;
    }

    private List<AuthSession> activeAccountSessions(String userId, String tenantId) {
        List<AuthSession> activeSessions = sessions.findByUserIdAndTenantIdAndRevokedAtIsNull(userId, tenantId);
        if (activeSessions == null || activeSessions.isEmpty()) {
            return List.of();
        }
        return activeSessions.stream().filter(this::isSessionActive).toList();
    }

    private void revokeSessions(List<AuthSession> activeSessions, OffsetDateTime revokedAt, String reason) {
        if (activeSessions.isEmpty()) {
            return;
        }
        activeSessions.forEach(session -> {
            session.setRevokedAt(revokedAt);
            session.setRevokedReason(reason);
        });
        sessions.saveAll(activeSessions);
    }

    private boolean isSessionActive(AuthSession session) {
        return session.getRevokedAt() == null && session.getExpiresAt() != null
                && session.getExpiresAt().isAfter(now());
    }

    private String trimToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private String firstNonBlank(String value, String fallback) {
        return isBlank(value) ? fallback : value.trim();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private enum SessionPlatform {
        WEB_DESKTOP,
        WEB_MOBILE
    }
}
