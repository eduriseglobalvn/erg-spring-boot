package com.erg.ergspringboot.auth.internal.session;

import com.erg.ergspringboot.exception.auth.AuthFailure;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owns explicit session logout and account-wide session revocation. */
@Service
public class AuthSessionLifecycleUseCase {

    private static final String DEFAULT_TENANT = "erg";
    static final String PREVIEW_DEVICE = "staff-preview:";

    private final AuthSessionRepository sessions;
    private final RealtimeHub realtime;

    public AuthSessionLifecycleUseCase(AuthSessionRepository sessions, RealtimeHub realtime) {
        this.sessions = sessions;
        this.realtime = realtime;
    }

    @Transactional
    public void logout(String userId, String tenantId, String sessionId) {
        AuthSession session = sessions.findBySessionIdAndUserIdAndTenantId(sessionId, userId, tenantId)
                .orElseThrow(AuthFailure.InvalidToken::new);
        session.setRevokedAt(now());
        session.setRevokedReason("logout");
        sessions.save(session);
        // Other revocation paths are caught by RealtimeSessionGuard within 20 s; a logout closes its sockets now.
        realtime.closeSessionsAfterCommit(List.of(sessionId));
    }

    @Transactional
    public int logoutAll(String userId, String tenantId) {
        List<AuthSession> activeSessions = activeAccountSessions(
                userId, firstNonBlank(tenantId, DEFAULT_TENANT));
        revokeSessions(activeSessions, now(), "logout_all");
        realtime.closeSessionsAfterCommit(activeSessions.stream().map(AuthSession::getSessionId).toList());
        return activeSessions.size();
    }

    /** "Đăng xuất tất cả thiết bị khác": every live session of the account except the caller's own. */
    @Transactional
    public int logoutOthers(String userId, String tenantId, String currentSessionId) {
        List<AuthSession> others = activeAccountSessions(userId, firstNonBlank(tenantId, DEFAULT_TENANT)).stream()
                .filter(session -> !session.getSessionId().equals(currentSessionId))
                .toList();
        revokeSessions(others, now(), "logout_others");
        realtime.closeSessionsAfterCommit(others.stream().map(AuthSession::getSessionId).toList());
        return others.size();
    }

    /** A staff member looking at the student portal as the class's test student. */
    @Transactional(readOnly = true)
    public boolean isPreview(String tenantId, String sessionId) {
        return sessions.findBySessionIdAndTenantId(sessionId, tenantId)
                .map(AuthSession::getDeviceId).filter(device -> device.startsWith(PREVIEW_DEVICE)).isPresent();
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
        return session.getRevokedAt() == null
                && session.getExpiresAt() != null
                && session.getExpiresAt().isAfter(now());
    }

    private String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
