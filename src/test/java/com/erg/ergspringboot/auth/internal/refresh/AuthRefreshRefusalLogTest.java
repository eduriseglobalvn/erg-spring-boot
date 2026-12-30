package com.erg.ergspringboot.auth.internal.refresh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.auth.AuthTokenService;
import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.request.auth.AuthRequests.RefreshRequest;
import com.erg.ergspringboot.exception.auth.AuthFailure;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class AuthRefreshRefusalLogTest {

    private static final String TOKEN = "refresh-token-secret";

    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final AuthTokenService tokens = new AuthTokenService();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private void refuse(AuthSession stored) {
        String hash = tokens.hashToken(TOKEN);
        when(sessions.lockByRefreshTokenHash(hash)).thenReturn(Optional.ofNullable(stored));
        when(sessions.findByRefreshTokenHash(hash)).thenReturn(Optional.ofNullable(stored));
        AuthRefreshUseCase refresh = new AuthRefreshUseCase(sessions, tokens, mock(UserRepository.class));
        refresh.setMeterRegistry(meters);
        assertThatThrownBy(() -> refresh.refresh(new RefreshRequest(TOKEN, "web"), new AuthClientContext("127.0.0.1", "JUnit", "web", null, "fp")))
                .isInstanceOf(AuthFailure.InvalidToken.class);
    }

    private static AuthSession session(OffsetDateTime expiresAt) {
        AuthSession session = new AuthSession();
        session.setUserId("user-1");
        session.setExpiresAt(expiresAt);
        return session;
    }

    @Test
    void everyRefusalSaysWhyWithoutTheToken(CapturedOutput output) {
        refuse(session(OffsetDateTime.now().minusMinutes(1)));
        AuthSession revoked = session(OffsetDateTime.now().plusDays(1));
        revoked.setRevokedAt(OffsetDateTime.now());
        revoked.setRevokedReason("session_replaced");
        refuse(revoked);
        refuse(null);

        assertThat(output).contains("AUTH_REFRESH_REFUSED user=user-1 reason=session_expired")
                .contains("AUTH_REFRESH_REFUSED user=user-1 reason=session_revoked revoked=session_replaced")
                .contains("AUTH_REFRESH_REFUSED user=null reason=token_unknown")
                .doesNotContain(TOKEN).doesNotContain(tokens.hashToken(TOKEN));
        assertThat(meters.get("erg.auth.refresh.refused").tag("reason", "session_expired").counter().count()).isEqualTo(1);
    }
}
