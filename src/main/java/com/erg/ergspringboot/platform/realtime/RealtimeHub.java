package com.erg.ergspringboot.platform.realtime;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The one {@code /ws} socket per browser tab. Client frames are {@code {"op":"sub"|"unsub"|"msg"|"ping","topic",
 * "type","data"}}; server frames are {@code {"topic","type","data","seq"?}} plus {@code {"op":"pong"}} and
 * {@code {"op":"closed","topic"}}. Topics are {@code <prefix>:<key>}; each prefix belongs to a {@link RealtimeChannel}.
 *
 * <p>shortcut: subscribers live in this JVM only; with several backend instances add Redis pub/sub behind
 * {@link #publish}.
 */
@Component
public class RealtimeHub extends TextWebSocketHandler {

    static final String CALLER = "realtimeCaller";
    private static final Logger LOG = LoggerFactory.getLogger(RealtimeHub.class);
    private static final int MAX_FRAME_CHARS = 16_384;
    private static final int MAX_TOPICS_PER_SOCKET = 16;
    // Tomcat's default 8 KB text buffer would close the socket (1009) before our own size check could answer.
    private static final int TEXT_BUFFER_BYTES = 64 * 1024;
    static final int MAX_SOCKETS_PER_USER = 10;
    // Browsers answer protocol pings themselves, even in throttled background tabs; nginx drops a socket
    // silent for 60 s and Cloudflare for 100 s, so ping well inside both and reap sockets that stop answering.
    static final long PING_EVERY_MS = 25_000;
    static final long DEAD_AFTER_MS = 80_000;
    private static final String PONG = "{\"op\":\"pong\"}";
    private static final Set<String> KNOWN_OPS = Set.of("ping", "sub", "unsub", "msg");

    private final Map<String, RealtimeChannel> channels;
    private final ObjectMapper mapper;
    private final Map<String, Socket> sockets = new ConcurrentHashMap<>();
    private final Map<String, Set<Sub>> byTopic = new ConcurrentHashMap<>();
    // Every tag value below comes from a fixed server-side set, never from client input (bounded series).
    private final MeterRegistry metrics;
    private final Counter sent;
    private final Counter sendFailures;

    public RealtimeHub(List<RealtimeChannel> channels, ObjectMapper mapper, MeterRegistry metrics) {
        this.channels = channels.stream().collect(Collectors.toMap(RealtimeChannel::prefix, Function.identity()));
        this.mapper = mapper;
        this.metrics = metrics;
        this.sent = metrics.counter("erg.realtime.messages.sent");
        this.sendFailures = metrics.counter("erg.realtime.send.failures");
        metrics.gauge("erg.realtime.sockets", sockets, Map::size);
        metrics.gauge("erg.realtime.topics", byTopic, Map::size);
        metrics.gauge("erg.realtime.subscriptions", byTopic, m -> m.values().stream().mapToInt(Set::size).sum());
    }

    // ---- publishing -----------------------------------------------------------------------------------------

    /** Sends {@code {topic,type,data}} to every socket subscribed to {@code topic}; no-op when nobody listens. */
    public void publish(String topic, String type, Object data) {
        Set<Sub> subs = byTopic.get(topic);
        if (subs == null || subs.isEmpty()) return;
        String json = frame(topic, type, data);
        for (Sub sub : subs) sub.send(json);
    }

    /** {@link #publish} once the current transaction commits, so clients never see a change that rolled back. */
    public void publishAfterCommit(String topic, String type, Object data) {
        afterCommit(() -> publish(topic, type, data));
    }

    /** {@link #closeSessions} once the revoking transaction commits (a rolled-back logout keeps its sockets). */
    public void closeSessionsAfterCommit(Collection<String> sessionIds) {
        Set<String> ids = Set.copyOf(sessionIds);
        afterCommit(() -> closeSessions(ids));
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /** Lets a publisher skip building a costly frame when nobody follows {@code topic}. */
    public int subscriberCount(String topic) {
        Set<Sub> subs = byTopic.get(topic);
        return subs == null ? 0 : subs.size();
    }

    // ---- socket lifecycle -----------------------------------------------------------------------------------

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        if (!(session.getAttributes().get(CALLER) instanceof Caller caller)) {
            metrics.counter("erg.realtime.connections", "result", "unauthenticated").increment();
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        String userId = caller.principal() == null ? null : caller.principal().userId();
        String sessionId = caller.principal() == null ? null : caller.principal().sessionId();
        if (userId != null && sockets.values().stream().filter(s -> userId.equals(s.userId)).count() >= MAX_SOCKETS_PER_USER) {
            metrics.counter("erg.realtime.connections", "result", "too_many_sockets").increment();
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Too many sockets"));
            return;
        }
        session.setTextMessageSizeLimit(TEXT_BUFFER_BYTES);
        WebSocketSession out = new ConcurrentWebSocketSessionDecorator(session, 5_000, 256 * 1024);
        sockets.put(session.getId(), new Socket(out, caller, userId, sessionId, new ConcurrentHashMap<>(), new AtomicLong(System.currentTimeMillis())));
        metrics.counter("erg.realtime.connections", "result", "opened").increment();
    }

    /** Login sessions that hold at least one open socket. */
    public Set<String> openSessionIds() {
        return sockets.values().stream().map(Socket::sessionId).filter(id -> id != null).collect(Collectors.toSet());
    }

    /** Closes every socket opened by these login sessions (logged out, revoked or expired). */
    public void closeSessions(Collection<String> sessionIds) {
        if (sessionIds.isEmpty()) return;
        for (Socket socket : sockets.values()) {
            if (socket.sessionId == null || !sessionIds.contains(socket.sessionId)) continue;
            try {
                socket.out.close(CloseStatus.POLICY_VIOLATION.withReason("Session ended"));
            } catch (IOException | RuntimeException failure) {
                LOG.debug("Realtime close failed: {}", failure.toString());
            }
        }
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        Socket socket = sockets.get(session.getId());
        if (socket != null) socket.seenAt.set(System.currentTimeMillis());
    }

    @Scheduled(fixedDelay = PING_EVERY_MS, initialDelay = PING_EVERY_MS)
    void pingAll() {
        sweep(System.currentTimeMillis());
    }

    /** Pings every socket and closes the ones that sent nothing (not even a pong) for {@link #DEAD_AFTER_MS}. */
    void sweep(long now) {
        for (Socket socket : sockets.values()) {
            try {
                if (now - socket.seenAt.get() > DEAD_AFTER_MS) socket.out.close(CloseStatus.SESSION_NOT_RELIABLE);
                else socket.out.sendMessage(new PingMessage());
            } catch (IOException | RuntimeException failure) {
                LOG.debug("Realtime ping failed: {}", failure.toString());
            }
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Socket socket = sockets.get(session.getId());
        if (socket == null) return;
        socket.seenAt.set(System.currentTimeMillis());
        String payload = message.getPayload();
        if (payload.length() > MAX_FRAME_CHARS) {
            error(socket, null, "TOO_LARGE", "Message too large");
            return;
        }
        JsonNode tree;
        try {
            tree = mapper.readTree(payload);
        } catch (RuntimeException unreadable) {
            error(socket, null, "BAD_MESSAGE", "Could not read the message");
            return;
        }
        String topic = tree.path("topic").asString("");
        String op = tree.path("op").asString("");
        metrics.counter("erg.realtime.messages.received", "op", KNOWN_OPS.contains(op) ? op : "other").increment();
        switch (op) {
            case "ping" -> write(socket, PONG);
            case "sub" -> subscribe(socket, topic, tree.path("data"));
            case "unsub" -> {
                Sub sub = socket.subs.get(topic);
                if (sub != null && detach(sub)) sub.handle.onClose();
            }
            case "msg" -> {
                Sub sub = socket.subs.get(topic);
                if (sub == null) {
                    error(socket, topic, "NOT_SUBSCRIBED", "Subscribe to the topic first");
                    return;
                }
                try {
                    sub.handle.onMessage(tree.path("type").asString(""), tree.path("data"));
                } catch (RuntimeException failure) {
                    LOG.warn("Realtime message on {} failed: {}", topic, failure.toString());
                    error(socket, topic, "BAD_MESSAGE", "Could not process the message");
                }
            }
            default -> error(socket, topic, "BAD_MESSAGE", "Unknown op");
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Socket socket = sockets.remove(session.getId());
        if (socket == null) return;
        metrics.counter("erg.realtime.disconnects", "reason", closeReason(status)).increment();
        for (Sub sub : socket.subs.values()) {
            if (detach(sub)) sub.handle.onClose();
        }
    }

    /** Why a socket ended; 1006 (no close frame) is the one that means a dropped network or a killed proxy. */
    private static String closeReason(CloseStatus status) {
        return switch (status.getCode()) {
            case 1000 -> "normal";
            case 1001 -> "going_away";
            case 1006 -> "abnormal";
            case 1008 -> "policy";
            case 1009 -> "too_big";
            case 1011 -> "server_error";
            case 4500 -> "unresponsive";
            default -> "other";
        };
    }

    private void subscribe(Socket socket, String topic, JsonNode data) {
        int colon = topic.indexOf(':');
        RealtimeChannel channel = colon > 0 && colon < topic.length() - 1 ? channels.get(topic.substring(0, colon)) : null;
        if (channel == null) {
            error(socket, topic, "UNKNOWN_TOPIC", "Unknown topic");
            return;
        }
        Sub existing = socket.subs.get(topic);
        // A repeated sub (a resume after reconnect logic on the client) starts over so the channel sends fresh state.
        if (existing != null && detach(existing)) existing.handle.onClose();
        if (socket.subs.size() >= MAX_TOPICS_PER_SOCKET) {
            error(socket, topic, "TOO_MANY_TOPICS", "Too many subscriptions on one socket");
            return;
        }
        Sub sub = new Sub(socket, topic);
        socket.subs.put(topic, sub);
        byTopic.compute(topic, (key, set) -> {
            Set<Sub> subs = set == null ? ConcurrentHashMap.newKeySet() : set;
            subs.add(sub);
            return subs;
        });
        try {
            sub.handle = channel.subscribe(socket.caller, topic.substring(colon + 1), data, sub);
            metrics.counter("erg.realtime.subscribes", "channel", channel.prefix()).increment();
        } catch (RealtimeRejection rejected) {
            detach(sub);
            error(socket, topic, rejected.code(), rejected.getMessage());
        } catch (RuntimeException failure) {
            detach(sub);
            LOG.warn("Realtime subscribe to {} failed: {}", topic, failure.toString());
            error(socket, topic, "INTERNAL", "Could not subscribe");
        }
    }

    /** Removes the subscription once; false when it was already gone. */
    private boolean detach(Sub sub) {
        if (!sub.socket.subs.remove(sub.topic, sub)) return false;
        sub.open = false;
        byTopic.computeIfPresent(sub.topic, (key, set) -> {
            set.remove(sub);
            return set.isEmpty() ? null : set;
        });
        return true;
    }

    private void error(Socket socket, String topic, String code, String message) {
        metrics.counter("erg.realtime.errors", "code", code).increment();
        write(socket, frame(topic, "error", Map.of("code", code, "message", message)));
    }

    private String frame(String topic, String type, Object data) {
        Map<String, Object> frame = new LinkedHashMap<>();
        if (topic != null && !topic.isEmpty()) frame.put("topic", topic);
        frame.put("type", type);
        frame.put("data", data);
        return mapper.writeValueAsString(frame);
    }

    private void write(Socket socket, String json) {
        try {
            socket.out.sendMessage(new TextMessage(json));
            sent.increment();
        } catch (IOException | RuntimeException failure) {
            sendFailures.increment();
            LOG.debug("Realtime write failed: {}", failure.toString());
        }
    }

    private record Socket(WebSocketSession out, Caller caller, String userId, String sessionId, Map<String, Sub> subs, AtomicLong seenAt) { }

    private final class Sub implements RealtimeSink {
        final Socket socket;
        final String topic;
        volatile RealtimeSubscription handle = RealtimeSubscription.NONE;
        volatile boolean open = true;

        Sub(Socket socket, String topic) {
            this.socket = socket;
            this.topic = topic;
        }

        @Override
        public void send(String frameJson) {
            if (open) write(socket, frameJson);
        }

        @Override
        public void close() {
            if (detach(this)) write(socket, "{\"op\":\"closed\",\"topic\":" + mapper.writeValueAsString(topic) + "}");
        }
    }
}
