package com.erg.ergspringboot.auth.internal.session;

import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * A socket is authorised once, at the handshake. This closes the sockets of login sessions that have since ended
 * (logout, logout-all, password or credential reset, account locked, expiry), whichever path revoked them.
 * Each instance checks only its own sockets, so no cluster lock.
 */
@Component
public class RealtimeSessionGuard {
    private static final int CHUNK = 500;

    private final RealtimeHub hub;
    private final AuthSessionRepository sessions;

    public RealtimeSessionGuard(RealtimeHub hub, AuthSessionRepository sessions) {
        this.hub = hub;
        this.sessions = sessions;
    }

    @Scheduled(fixedDelay = 20_000, initialDelay = 20_000)
    public void closeEndedSessions() {
        List<String> open = new ArrayList<>(hub.openSessionIds());
        if (open.isEmpty()) return;
        Set<String> ended = new HashSet<>(open);
        // user_sessions is RLS-protected and a scheduler thread has no request tenant.
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            for (int from = 0; from < open.size(); from += CHUNK) {
                sessions.findLiveSessionIds(open.subList(from, Math.min(open.size(), from + CHUNK))).forEach(ended::remove);
            }
        }
        hub.closeSessions(ended);
    }
}
