package com.erg.ergspringboot.platform.realtime;

import com.erg.ergspringboot.platform.security.ErgPrincipal;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.JsonNode;

/**
 * A family of topics {@code <prefix>:<key>} on the shared {@code /ws} socket. Each feature registers one bean; the
 * hub routes frames by prefix and never decides access itself.
 */
public interface RealtimeChannel {

    /** The part before the colon, e.g. {@code game} for {@code game:42}. */
    String prefix();

    /**
     * Checks that {@code caller} may follow {@code key} and starts the subscription. Throw {@link RealtimeRejection}
     * to refuse; the client gets an error frame and no subscription is kept.
     */
    RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink);

    /** Who opened the socket, captured at the handshake (there is no SecurityContext on socket threads). */
    record Caller(ErgPrincipal principal, Authentication authentication) { }
}
