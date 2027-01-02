package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.JsonNode;

/**
 * Topic {@code chat:<conversationId>}, followed by whoever may read the conversation ({@link ChatService}). Server
 * frames: {@code message}, {@code hidden {messageId}}, {@code read {userId, messageId}},
 * {@code reaction {messageId, heartCount, userId, on, reactions, emoji}} and
 * {@code typing {userId}}; the client sends {@code typing}, relayed at most once per two seconds per user.
 */
@Component
public class ChatRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "chat";
    static final String SUPPORT_PERMISSION = "support.ticket.manage";
    private static final long TYPING_GAP_MS = 2_000;

    private final ChatService chat;
    private final MethodAuthorizationEvaluator permissions;
    private final RealtimeHub hub;
    private final Clock clock;
    private final Map<String, Long> typedAt = new ConcurrentHashMap<>();

    // @Lazy: the hub collects every channel, this channel publishes through the hub.
    @Autowired // two constructors: Spring needs to be told which one
    public ChatRealtimeChannel(ChatService chat, MethodAuthorizationEvaluator permissions, @Lazy RealtimeHub hub) {
        this(chat, permissions, hub, Clock.systemUTC());
    }

    ChatRealtimeChannel(ChatService chat, MethodAuthorizationEvaluator permissions, RealtimeHub hub, Clock clock) {
        this.chat = chat;
        this.permissions = permissions;
        this.hub = hub;
        this.clock = clock;
    }

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String conversationId, JsonNode data, RealtimeSink sink) {
        ErgPrincipal principal = caller.principal();
        if (principal == null) throw new RealtimeRejection("FORBIDDEN", "Not signed in");
        String tenantId = principal.tenantId();
        String userId = principal.userId();
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, userId, "elearning"))) {
            // shortcut: support-permission revocation applies at next WebSocket handshake;
            // open sockets keep receiving until reconnect, upgrade by re-checking per frame or kicking sessions on role change
            chat.requireReadable(new ChatActor(tenantId, userId,
                    permissions.isAllowedAny(caller.authentication(), SUPPORT_PERMISSION, "*")), conversationId);
        } catch (ResourceNotFoundException denied) {
            throw new RealtimeRejection("NOT_FOUND", "Conversation not found");
        }
        return new RealtimeSubscription() {
            @Override
            public void onMessage(String type, JsonNode message) {
                if ("typing".equals(type) && mayType(tenantId + ":" + userId)) {
                    hub.publish(topic(conversationId), "typing", Map.of("userId", userId));
                }
            }
        };
    }

    // The events are published inside ChatService's transaction: only committed changes reach clients.

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void messageSent(ChatMessageSent event) {
        hub.publish(topic(event.conversationId()), "message", event.message());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void messageHidden(ChatMessageHidden event) {
        hub.publish(topic(event.conversationId()), "hidden", Map.of("messageId", event.messageId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void messageRead(ChatMessageRead event) {
        hub.publish(topic(event.conversationId()), "read",
                Map.of("userId", event.userId(), "messageId", event.messageId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void reactionChanged(ChatReactionChanged event) {
        Map<String, Object> frame = new java.util.LinkedHashMap<>();
        frame.put("messageId", event.messageId());
        frame.put("heartCount", event.heartCount());
        frame.put("userId", event.userId());
        frame.put("on", event.on());
        frame.put("reactions", event.reactions());
        frame.put("emoji", event.emoji()); // null when the reaction was removed
        hub.publish(topic(event.conversationId()), "reaction", frame);
    }

    private boolean mayType(String user) {
        long now = clock.millis();
        boolean[] allowed = {false};
        typedAt.compute(user, (key, last) -> {
            allowed[0] = last == null || now - last >= TYPING_GAP_MS;
            return allowed[0] ? Long.valueOf(now) : last;
        });
        return allowed[0];
    }

    private static String topic(String conversationId) {
        return PREFIX + ":" + conversationId;
    }
}
