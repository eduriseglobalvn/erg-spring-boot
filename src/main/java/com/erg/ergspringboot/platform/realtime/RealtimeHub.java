package com.erg.ergspringboot.platform.realtime;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.socket.CloseStatus;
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
    private static final String PONG = "{\"op\":\"pong\"}";

    private final Map<String, RealtimeChannel> channels;
    private final ObjectMapper mapper;
    private final Map<String, Socket> sockets = new ConcurrentHashMap<>();
    private final Map<String, Set<Sub>> byTopic = new ConcurrentHashMap<>();

    public RealtimeHub(List<RealtimeChannel> channels, ObjectMapper mapper) {
        this.channels = channels.stream().collect(Collectors.toMap(RealtimeChannel::prefix, Function.identity()));
        this.mapper = mapper;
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
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publish(topic, type, data);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publish(topic, type, data);
            }
        });
    }

    int subscriberCount(String topic) {
        Set<Sub> subs = byTopic.get(topic);
        return subs == null ? 0 : subs.size();
    }

    // ---- socket lifecycle -----------------------------------------------------------------------------------

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        if (!(session.getAttributes().get(CALLER) instanceof Caller caller)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        WebSocketSession out = new ConcurrentWebSocketSessionDecorator(session, 5_000, 256 * 1024);
        sockets.put(session.getId(), new Socket(out, caller, new ConcurrentHashMap<>()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Socket socket = sockets.get(session.getId());
        if (socket == null) return;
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
        switch (tree.path("op").asString("")) {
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
        for (Sub sub : socket.subs.values()) {
            if (detach(sub)) sub.handle.onClose();
        }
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
        write(socket, frame(topic, "error", Map.of("code", code, "message", message)));
    }

    private String frame(String topic, String type, Object data) {
        Map<String, Object> frame = new LinkedHashMap<>();
        if (topic != null && !topic.isEmpty()) frame.put("topic", topic);
        frame.put("type", type);
        frame.put("data", data);
        return mapper.writeValueAsString(frame);
    }

    private static void write(Socket socket, String json) {
        try {
            socket.out.sendMessage(new TextMessage(json));
        } catch (IOException | RuntimeException failure) {
            LOG.debug("Realtime write failed: {}", failure.toString());
        }
    }

    private record Socket(WebSocketSession out, Caller caller, Map<String, Sub> subs) { }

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
