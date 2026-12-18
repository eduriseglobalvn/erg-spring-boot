package com.erg.ergspringboot.platform.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Routing on the shared socket: ops, per-topic access, publish fan-out, server-side close and cleanup. */
class RealtimeHubTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final List<String> events = new ArrayList<>();
    private RealtimeSink lastSink;

    private final RealtimeChannel echo = new RealtimeChannel() {
        @Override
        public String prefix() {
            return "echo";
        }

        @Override
        public RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink) {
            if (key.equals("secret")) throw new RealtimeRejection("FORBIDDEN", "no");
            lastSink = sink;
            return new RealtimeSubscription() {
                @Override
                public void onMessage(String type, JsonNode message) {
                    events.add("msg:" + key + ":" + type);
                }

                @Override
                public void onClose() {
                    events.add("close:" + key);
                }
            };
        }
    };

    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final RealtimeHub hub = new RealtimeHub(List.of(echo), mapper, metrics);

    private final class Client {
        final List<JsonNode> received = new ArrayList<>();
        final WebSocketSession session = mock(WebSocketSession.class);

        Client(String id) throws Exception {
            this(id, null);
        }

        Client(String id, ErgPrincipal principal) throws Exception {
            Map<String, Object> attributes = new HashMap<>();
            attributes.put(RealtimeHub.CALLER, new Caller(principal, null));
            when(session.getId()).thenReturn(id);
            when(session.getAttributes()).thenReturn(attributes);
            when(session.isOpen()).thenReturn(true);
            doAnswer(call -> {
                received.add(mapper.readTree(((TextMessage) call.getArgument(0)).getPayload()));
                return null;
            }).when(session).sendMessage(any());
            hub.afterConnectionEstablished(session);
        }

        void send(String json) {
            hub.handleTextMessage(session, new TextMessage(json));
        }

        JsonNode last() {
            return received.get(received.size() - 1);
        }
    }

    @Test
    void routesOpsByTopicAndCleansUpOnClose() throws Exception {
        Client client = new Client("s1");
        client.send("{\"op\":\"ping\"}");
        assertThat(client.last().path("op").asString("")).isEqualTo("pong");

        client.send("{\"op\":\"sub\",\"topic\":\"nope:1\"}");
        assertThat(client.last().path("data").path("code").asString("")).isEqualTo("UNKNOWN_TOPIC");
        client.send("{\"op\":\"sub\",\"topic\":\"echo:secret\"}");
        assertThat(client.last().path("data").path("code").asString("")).isEqualTo("FORBIDDEN");
        assertThat(hub.subscriberCount("echo:secret")).isZero();

        client.send("{\"op\":\"sub\",\"topic\":\"echo:a\"}");
        client.send("{\"op\":\"msg\",\"topic\":\"echo:a\",\"type\":\"hello\"}");
        assertThat(events).containsExactly("msg:a:hello");
        hub.publish("echo:a", "news", Map.of("n", 1));
        assertThat(client.last().path("topic").asString("")).isEqualTo("echo:a");
        assertThat(client.last().path("data").path("n").asInt()).isEqualTo(1);

        client.send("{\"op\":\"unsub\",\"topic\":\"echo:a\"}");
        assertThat(events).containsExactly("msg:a:hello", "close:a");
        int before = client.received.size();
        hub.publish("echo:a", "news", Map.of());
        assertThat(client.received).hasSize(before);
        client.send("{\"op\":\"msg\",\"topic\":\"echo:a\",\"type\":\"late\"}");
        assertThat(client.last().path("data").path("code").asString("")).isEqualTo("NOT_SUBSCRIBED");

        client.send("{\"op\":\"sub\",\"topic\":\"echo:b\"}");
        hub.afterConnectionClosed(client.session, CloseStatus.NORMAL);
        assertThat(events).endsWith("close:b");
        assertThat(hub.subscriberCount("echo:b")).isZero();
    }

    @Test
    void serverCloseEndsOnlyThatSubscriptionWithoutCallingOnClose() throws Exception {
        Client client = new Client("s2");
        client.send("{\"op\":\"sub\",\"topic\":\"echo:x\"}");
        lastSink.close();
        assertThat(client.last().path("op").asString("")).isEqualTo("closed");
        assertThat(client.last().path("topic").asString("")).isEqualTo("echo:x");
        assertThat(hub.subscriberCount("echo:x")).isZero();
        int before = client.received.size();
        lastSink.send("{\"topic\":\"echo:x\",\"type\":\"after\"}");
        assertThat(client.received).hasSize(before);
        hub.afterConnectionClosed(client.session, CloseStatus.NORMAL);
        assertThat(events).doesNotContain("close:x");
    }

    @Test
    void pingsLiveSocketsAndClosesSilentOnes() throws Exception {
        Client client = new Client("s3");
        long now = System.currentTimeMillis();
        hub.sweep(now);
        verify(client.session).sendMessage(any(PingMessage.class));
        verify(client.session, never()).close(any());
        hub.sweep(now + RealtimeHub.DEAD_AFTER_MS + 1_000);
        verify(client.session).close(CloseStatus.SESSION_NOT_RELIABLE);
    }

    @Test
    void capsSocketsPerUser() throws Exception {
        ErgPrincipal user = mock(ErgPrincipal.class);
        when(user.userId()).thenReturn("u1");
        for (int i = 0; i < RealtimeHub.MAX_SOCKETS_PER_USER; i++) new Client("u" + i, user);
        Client extra = new Client("extra", user);
        verify(extra.session).close(any());
        extra.send("{\"op\":\"ping\"}");
        assertThat(extra.received).isEmpty();
    }

    @Test
    void closesOnlyTheSocketsOfEndedSessions() throws Exception {
        Client ended = new Client("e1", principal("u1", "session-a"));
        Client live = new Client("e2", principal("u1", "session-b"));
        assertThat(hub.openSessionIds()).containsExactlyInAnyOrder("session-a", "session-b");
        hub.closeSessions(List.of("session-a"));
        verify(ended.session).close(any());
        verify(live.session, never()).close(any());
    }

    @Test
    void countsSocketsSubscriptionsMessagesAndDisconnects() throws Exception {
        Client client = new Client("m1");
        client.send("{\"op\":\"sub\",\"topic\":\"echo:a\"}");
        client.send("{\"op\":\"sub\",\"topic\":\"nope:1\"}");
        client.send("{\"op\":\"" + "x".repeat(40) + "\"}");
        hub.publish("echo:a", "news", Map.of());

        assertThat(metrics.get("erg.realtime.sockets").gauge().value()).isEqualTo(1);
        assertThat(metrics.get("erg.realtime.subscriptions").gauge().value()).isEqualTo(1);
        assertThat(metrics.get("erg.realtime.connections").tag("result", "opened").counter().count()).isEqualTo(1);
        assertThat(metrics.get("erg.realtime.subscribes").tag("channel", "echo").counter().count()).isEqualTo(1);
        assertThat(metrics.get("erg.realtime.messages.received").tag("op", "sub").counter().count()).isEqualTo(2);
        // An op the client made up must not become its own series.
        assertThat(metrics.get("erg.realtime.messages.received").tag("op", "other").counter().count()).isEqualTo(1);
        assertThat(metrics.get("erg.realtime.errors").tag("code", "UNKNOWN_TOPIC").counter().count()).isEqualTo(1);
        // Two error frames and one published frame.
        assertThat(metrics.get("erg.realtime.messages.sent").counter().count()).isEqualTo(3);

        hub.afterConnectionClosed(client.session, CloseStatus.NO_CLOSE_FRAME);
        assertThat(metrics.get("erg.realtime.sockets").gauge().value()).isZero();
        assertThat(metrics.get("erg.realtime.subscriptions").gauge().value()).isZero();
        assertThat(metrics.get("erg.realtime.disconnects").tag("reason", "abnormal").counter().count()).isEqualTo(1);
    }

    private static ErgPrincipal principal(String userId, String sessionId) {
        ErgPrincipal principal = mock(ErgPrincipal.class);
        when(principal.userId()).thenReturn(userId);
        when(principal.sessionId()).thenReturn(sessionId);
        return principal;
    }
}
