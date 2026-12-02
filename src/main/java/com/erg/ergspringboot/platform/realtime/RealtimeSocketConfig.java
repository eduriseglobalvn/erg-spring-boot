package com.erg.ergspringboot.platform.realtime;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.web.ErgHttpProperties;
import java.util.Arrays;
import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

/**
 * Registers {@code /ws}. The upgrade request passes the normal security filter chain. A browser cannot send the
 * {@code Authorization} header on it, so the access token rides in the subprotocol list ({@code erg},
 * {@code bearer.<token>}) and the server answers {@code erg}: a browser drops a socket whose answer names no protocol
 * it offered. The interceptor only copies the authenticated caller into the socket; each channel checks access per
 * topic.
 */
@Configuration
@EnableWebSocket
public class RealtimeSocketConfig implements WebSocketConfigurer {

    public static final String PATH = "/ws";
    public static final String PROTOCOL = "erg";

    private final RealtimeHub hub;
    private final ErgHttpProperties http;

    public RealtimeSocketConfig(RealtimeHub hub, ErgHttpProperties http) {
        this.hub = hub;
        this.http = http;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] origins = Arrays.stream(String.valueOf(http.getCors().getAllowedOrigins()).split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
        DefaultHandshakeHandler handshake = new DefaultHandshakeHandler();
        handshake.setSupportedProtocols(PROTOCOL);
        registry.addHandler(hub, PATH)
                .setHandshakeHandler(handshake)
                .addInterceptors(new CallerInterceptor())
                .setAllowedOriginPatterns(origins);
    }

    private static final class CallerInterceptor implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                       Map<String, Object> attributes) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || !(auth.getPrincipal() instanceof ErgPrincipal principal)) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            attributes.put(RealtimeHub.CALLER, new Caller(principal, auth));
            return true;
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                   Exception exception) {
        }
    }
}
