package com.erg.ergspringboot.auth.internal.refresh;

import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.request.auth.AuthRequests.RefreshRequest;
import com.erg.ergspringboot.common.response.auth.AuthResponses.TokenResponse;
import com.erg.ergspringboot.exception.auth.AuthFailure;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.RefreshTokenHistory;
import com.erg.ergspringboot.users.persistence.auth.SecurityEvent;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.auth.RefreshTokenHistoryRepository;
import com.erg.ergspringboot.users.persistence.auth.SecurityEventRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.auth.AuthTokenService;
import com.erg.ergspringboot.auth.internal.session.RememberedSession;
import com.erg.ergspringboot.utils.IdGenerator;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owns refresh-token rotation, durable replay history and per-session replay response. */
@Service
public class AuthRefreshUseCase {

    private static final Logger log = LoggerFactory.getLogger(AuthRefreshUseCase.class);
    private static final String DEFAULT_TENANT = "erg";
    private static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);
    /** A lost refresh response (3G, several tabs) is retried with the just-rotated token; that is not theft. */
    private static final Duration DEFAULT_REUSE_GRACE = Duration.ofSeconds(20);

    private final AuthSessionRepository sessions;
    private final AuthTokenService tokens;
    private final UserRepository users;
    private SecurityEventRepository securityEvents;
    private RefreshTokenHistoryRepository refreshHistory;
    private MeterRegistry meters;
    private Duration reuseGrace = DEFAULT_REUSE_GRACE;
    /** How long the access token replaced by a rotation stays valid for other tabs and in-flight requests. */
    private Duration accessRotationGrace = DEFAULT_REUSE_GRACE;

    @Autowired
    public AuthRefreshUseCase(
            AuthSessionRepository sessions,
            AuthTokenService tokens,
            UserRepository users,
            ObjectProvider<SecurityEventRepository> securityEvents,
            ObjectProvider<RefreshTokenHistoryRepository> refreshHistory,
            @Value("${erg.auth.refresh-reuse-grace:20s}") Duration reuseGrace,
            @Value("${erg.auth.access-rotation-grace:20s}") Duration accessRotationGrace) {
        this(sessions, tokens, users);
        this.securityEvents = securityEvents.getIfAvailable();
        this.refreshHistory = refreshHistory.getIfAvailable();
        this.reuseGrace = reuseGrace;
        this.accessRotationGrace = accessRotationGrace;
    }

    /** Compatibility constructor for the legacy facade and focused unit tests. */
    public AuthRefreshUseCase(AuthSessionRepository sessions, AuthTokenService tokens, UserRepository users) {
        this.sessions = sessions;
        this.tokens = tokens;
        this.users = users;
    }

    @Autowired(required = false)
    void setMeterRegistry(MeterRegistry meters) {
        this.meters = meters;
    }

    public void setSecurityEventRepository(SecurityEventRepository securityEvents) {
        this.securityEvents = securityEvents;
    }

    public void setRefreshTokenHistoryRepository(RefreshTokenHistoryRepository refreshHistory) {
        this.refreshHistory = refreshHistory;
    }

    public void setReuseGrace(Duration reuseGrace) {
        this.reuseGrace = reuseGrace;
    }

    /**
     * Replay handling revokes the session that token chain belongs to and records a CRITICAL event before
     * rejecting the request; {@code noRollbackFor} keeps that response durable.
     */
    @Transactional(noRollbackFor = AuthFailure.InvalidToken.class)
    public TokenResponse refresh(RefreshRequest request, AuthClientContext context) {
        String currentHash = tokens.hashToken(request.refreshToken());
        AuthSession session = sessions.lockByRefreshTokenHash(currentHash)
                .filter(this::isSessionActive)
                .orElse(null);
        if (session != null && !isUserActive(session)) {
            throw refused(session, "account_inactive");
        }
        if (session == null) {
            // Locked before any plain read so concurrent retries see the committed rotation, not a cached entity.
            AuthSession retried = sessions.lockByPreviousRefreshTokenHash(currentHash)
                    .filter(this::isSessionActive)
                    .filter(this::rotatedWithinReuseGrace)
                    .orElse(null);
            if (retried != null) {
                if (!isUserActive(retried)) {
                    throw refused(retried, "account_inactive");
                }
                // Fresh rotation off the latest token; previous hash and rotatedAt stay, so the window never extends.
                return rotate(retried, null);
            }
            AuthSession ended = sessions.findByRefreshTokenHash(currentHash).orElse(null);
            if (ended != null) throw refused(ended, ended.getRevokedAt() != null ? "session_revoked" : "session_expired");
            AuthSession replayed = sessions.findByPreviousRefreshTokenHash(currentHash).orElse(null);
            if (replayed == null && refreshHistory != null) {
                replayed = refreshHistory.findByTokenHash(currentHash)
                        .flatMap(history -> sessions.findBySessionIdAndTenantId(
                                history.getSessionId(), history.getTenantId()))
                        .orElse(null);
            }
            if (replayed == null) throw refused(null, "token_unknown");
            boolean live = isSessionActive(replayed);
            handleReplay(replayed, context);
            throw refused(replayed, live ? "token_reused" : replayed.getRevokedAt() != null ? "session_revoked" : "session_expired");
        }

        return rotate(session, currentHash);
    }

    /** {@code consumedHash} null = grace retry: the session keeps its previous hash and rotation time. */
    private TokenResponse rotate(AuthSession session, String consumedHash) {
        String accessToken = tokens.newToken();
        String refreshToken = tokens.newToken();
        OffsetDateTime now = now();
        if (consumedHash != null && refreshHistory != null) {
            RefreshTokenHistory history = new RefreshTokenHistory();
            history.setId(IdGenerator.newId());
            history.setTokenHash(consumedHash);
            history.setSessionId(session.getSessionId());
            history.setUserId(session.getUserId());
            history.setTenantId(firstNonBlank(session.getTenantId(), DEFAULT_TENANT));
            history.setConsumedAt(now);
            history.setExpiresAt(session.getExpiresAt());
            refreshHistory.save(history);
        }
        if (consumedHash != null) {
            session.setPreviousRefreshTokenHash(consumedHash);
            session.setRefreshTokenRotatedAt(now);
        }
        // The replaced token outlives the rotation by the grace only, and never its own expiry.
        OffsetDateTime previousUntil = now.plus(accessRotationGrace);
        OffsetDateTime previousExpiry = session.getAccessTokenExpiresAt();
        session.setPreviousAccessTokenHash(session.getAccessTokenHash());
        session.setPreviousAccessTokenExpiresAt(
                previousExpiry != null && previousExpiry.isBefore(previousUntil) ? previousExpiry : previousUntil);
        session.setAccessTokenHash(tokens.hashToken(accessToken));
        session.setRefreshTokenHash(tokens.hashToken(refreshToken));
        session.setLastActiveAt(now);
        session.setAccessTokenExpiresAt(now.plus(ACCESS_TOKEN_TTL));
        RememberedSession.slide(session, now);
        sessions.save(session);

        return new TokenResponse(accessToken, refreshToken, ACCESS_TOKEN_TTL.toSeconds(), "Bearer");
    }

    /** Why a teacher was signed out, in the log and as a counter: a fixed reason, the account id, the revocation's own reason. */
    private AuthFailure.InvalidToken refused(AuthSession session, String reason) {
        log.warn("AUTH_REFRESH_REFUSED user={} reason={} revoked={}", session == null ? null : session.getUserId(), reason,
                session == null ? null : session.getRevokedReason());
        if (meters != null) meters.counter("erg.auth.refresh.refused", "reason", reason).increment();
        return new AuthFailure.InvalidToken();
    }

    private void handleReplay(AuthSession replayed, AuthClientContext context) {
        OffsetDateTime now = now();
        // Only this token chain is exposed; the account's other devices hold their own chains and stay signed in
        // (a classroom TV replaying its token used to sign the teacher's phone out too).
        if (isSessionActive(replayed)) {
            replayed.setRevokedAt(now);
            replayed.setRevokedReason("refresh_token_reuse");
            sessions.save(replayed);
        }
        if (securityEvents != null) {
            SecurityEvent event = new SecurityEvent();
            event.setId(IdGenerator.newId());
            event.setTenantId(replayed.getTenantId());
            event.setUserId(replayed.getUserId());
            event.setSessionId(replayed.getSessionId());
            event.setEventType("REFRESH_TOKEN_REUSE");
            event.setSeverity("CRITICAL");
            event.setRiskCode("TOKEN_REPLAY");
            event.setResult("SESSIONS_REVOKED");
            event.setReason("rotated_refresh_token_reused");
            event.setIpAddress(context == null ? null : context.ipAddress());
            event.setDeviceId(context == null ? null : context.deviceId());
            event.setOccurredAt(now);
            securityEvents.save(event);
        }
    }

    private boolean isSessionActive(AuthSession session) {
        return session.getRevokedAt() == null
                && session.getExpiresAt() != null
                && session.getExpiresAt().isAfter(now());
    }

    private boolean rotatedWithinReuseGrace(AuthSession session) {
        OffsetDateTime rotatedAt = session.getRefreshTokenRotatedAt();
        return rotatedAt != null && !rotatedAt.plus(reuseGrace).isBefore(now());
    }

    private boolean isUserActive(AuthSession session) {
        return users.findByIdAndTenantId(session.getUserId(), firstNonBlank(session.getTenantId(), DEFAULT_TENANT))
                .map(user -> "ACTIVE".equalsIgnoreCase(user.getStatus()))
                .orElse(false);
    }

    private String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
