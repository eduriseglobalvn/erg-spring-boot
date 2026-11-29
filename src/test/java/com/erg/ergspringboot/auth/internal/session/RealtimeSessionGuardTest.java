package com.erg.ergspringboot.auth.internal.session;

import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Sockets outlive the handshake; the guard closes those whose login session has ended. */
class RealtimeSessionGuardTest {

    @Test
    void closesSocketsOfSessionsThatAreNoLongerLive() {
        RealtimeHub hub = mock(RealtimeHub.class);
        AuthSessionRepository sessions = mock(AuthSessionRepository.class);
        when(hub.openSessionIds()).thenReturn(Set.of("live", "revoked"));
        when(sessions.findLiveSessionIds(anyCollection())).thenReturn(List.of("live"));

        new RealtimeSessionGuard(hub, sessions).closeEndedSessions();

        verify(hub).closeSessions(Set.of("revoked"));
    }
}
