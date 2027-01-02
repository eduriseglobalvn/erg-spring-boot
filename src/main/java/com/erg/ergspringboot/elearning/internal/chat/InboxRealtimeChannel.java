package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Topic {@code inbox:me}, one per tab; an open one is what "online" means. Frames: {@code snapshot {online, lastSeen}} on
 * subscribe, {@code presence {userId, online, lastSeenAt}} about the subscriber's contacts (and, for anyone who is not
 * support staff, about support staff), and {@code conversation {conversationId, lastMessage, unreadDelta}} for a new
 * message, {@code locks} when chat between students is locked or opened. A user who hides
  * their presence is never announced, except as going offline at the moment they hide.
 * Every frame goes to one subscriber's sink: the topic name is the same for everybody, so publishing to it would reach
 * them all.
 *
 * <p>shortcut: presence và subscriber chỉ sống trong 1 JVM (như RealtimeHub), nhiều instance backend thì thêm Redis pub/sub sau publish.
 */
@Component
public class InboxRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "inbox";
    private static final String KEY = "me";
    private static final String TOPIC = PREFIX + ":" + KEY;
    private static final long PRESENCE_MIN_GAP_MS = 1_000;
    private static final Logger LOG = LoggerFactory.getLogger(InboxRealtimeChannel.class);

    private final ChatPresenceRegistry registry;
    private final ChatService chat;
    private final ChatModerationService moderation;
    private final ChatAccessPolicy policy;
    private final MethodAuthorizationEvaluator permissions;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Deferrer deferrer;
    private final Set<Subscriber> subscribers = ConcurrentHashMap.newKeySet();
    private final Map<String, Gate> gates = new ConcurrentHashMap<>();
    /** Users who just hid: their next presence frame says "offline" instead of being dropped. */
    private final Set<String> justHidden = ConcurrentHashMap.newKeySet();

    /** Runs a task later off the caller's thread; tests run it by hand. */
    interface Deferrer {
        void later(Runnable task, long delayMs);
    }

    // Identity equality: two tabs of one user are two subscribers.
    private static final class Subscriber {
        private final Caller caller;
        private final RealtimeSink sink;
        private final boolean support;
        private final Set<String> contacts;

        private Subscriber(Caller caller, RealtimeSink sink, boolean support, Set<String> contacts) {
            this.caller = caller;
            this.sink = sink;
            this.support = support;
            this.contacts = contacts;
        }

        private String tenantId() {
            return caller.principal().tenantId();
        }

        private String userId() {
            return caller.principal().userId();
        }
    }

    private record Gate(long sentAt, boolean pending) { }

    @Autowired // two constructors: Spring needs to be told which one
    public InboxRealtimeChannel(ChatPresenceRegistry registry, ChatService chat, ChatModerationService moderation,
            ChatAccessPolicy policy, MethodAuthorizationEvaluator permissions, ObjectMapper mapper) {
        this(registry, chat, moderation, policy, permissions, mapper, Clock.systemUTC(), scheduler());
    }

    InboxRealtimeChannel(ChatPresenceRegistry registry, ChatService chat, ChatModerationService moderation,
            ChatAccessPolicy policy, MethodAuthorizationEvaluator permissions, ObjectMapper mapper, Clock clock,
            Deferrer deferrer) {
        this.registry = registry;
        this.chat = chat;
        this.moderation = moderation;
        this.policy = policy;
        this.permissions = permissions;
        this.mapper = mapper;
        this.clock = clock;
        this.deferrer = deferrer;
    }

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink) {
        ErgPrincipal principal = caller.principal();
        if (principal == null) throw new RealtimeRejection("FORBIDDEN", "Not signed in");
        if (!KEY.equals(key)) throw new RealtimeRejection("NOT_FOUND", "Unknown inbox");
        String tenantId = principal.tenantId();
        String userId = principal.userId();
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, userId, "elearning"))) {
            // Read once per subscription; a class change shows after the next reconnect.
            Set<String> contacts = policy.contacts(tenantId, userId).stream().map(ChatContact::userId)
                    .collect(Collectors.toSet());
            // shortcut: support-permission revocation applies at next WebSocket handshake;
            // open sockets keep receiving until reconnect, upgrade by re-checking per frame or kicking sessions on role change
            Subscriber subscriber = new Subscriber(caller, sink, isSupport(caller), contacts);
            boolean cameOnline = registry.join(tenantId, userId);
            subscribers.add(subscriber);
            try {
                send(subscriber, "snapshot", Map.of("online", online(subscriber), "lastSeen", lastSeen(subscriber)));
            } catch (RuntimeException failure) {
                leave(subscriber);
                throw failure;
            }
            if (cameOnline) presenceChanged(tenantId, userId, subscriber.support);
            return new RealtimeSubscription() {
                @Override
                public void onClose() {
                    leave(subscriber);
                }
            };
        }
    }

    /**
     * The {@code conversation} nudge to recipients who may still read it (a revoked STAFF participant may not), and,
     * while a ticket is unclaimed, to the tenant's support staff so their queue refreshes. Those are not participants:
     * nothing is unread for them, so their {@code unreadDelta} is 0.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void messageSent(ChatMessageSent event) {
        String sender = event.message().senderId();
        Set<String> queue = subscribers.stream().anyMatch(s -> s.support && s.tenantId().equals(event.tenantId()))
                ? queueAudience(event) : Set.of();
        for (Subscriber subscriber : subscribers) {
            if (!subscriber.tenantId().equals(event.tenantId()) || subscriber.userId().equals(sender)) continue;
            boolean recipient = event.recipientUserIds().contains(subscriber.userId());
            if (!recipient && !queue.contains(subscriber.userId())) continue;
            Map<String, Object> frame = Map.of("conversationId", event.conversationId(),
                    "lastMessage", event.message(), "unreadDelta", recipient ? 1 : 0);
            try (TenantContext.Scope ignored = TenantContext.scope(
                    TenantContext.of(event.tenantId(), subscriber.userId(), "elearning"))) {
                // shortcut: support-permission revocation applies at next WebSocket handshake;
                // open sockets keep receiving until reconnect, upgrade by re-checking per frame or kicking sessions on role change
                chat.requireReadable(new ChatActor(event.tenantId(), subscriber.userId(), isSupport(subscriber.caller)),
                        event.conversationId());
                send(subscriber, "conversation", frame);
            } catch (ResourceNotFoundException revoked) {
                LOG.debug("Inbox frame withheld: recipient may no longer read {}", event.conversationId());
            }
        }
    }

    /** {@code locks}: whether this student may write changed, so their open room follows at once. They read their list again. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void studentLockChanged(ChatStudentLockChanged event) {
        for (Subscriber subscriber : subscribers) {
            if (subscriber.tenantId().equals(event.tenantId()) && subscriber.userId().equals(event.userId())) {
                send(subscriber, "locks", Map.of());
            }
        }
    }

    /**
     * {@code locks}: chat between students was locked or opened, so an open room changes at once. A teacher's lock goes to the people
     * they may message (their students among them), an admin's to everyone but support staff. It carries nothing; the client reads its list again.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void peerLockChanged(ChatPeerLockChanged event) {
        for (Subscriber subscriber : subscribers) {
            if (subscriber.support || !subscriber.tenantId().equals(event.tenantId())) continue;
            if (event.teacherId() == null || subscriber.contacts.contains(event.teacherId())) send(subscriber, "locks", Map.of());
        }
    }

    private Set<String> queueAudience(ChatMessageSent event) {
        try (TenantContext.Scope ignored = TenantContext.scope(
                TenantContext.of(event.tenantId(), event.message().senderId(), "elearning"))) {
            return moderation.unclaimedTicketAudience(event.tenantId(), event.conversationId());
        } catch (RuntimeException failure) {
            // The 30 s poll of the queue still catches it.
            LOG.warn("Support queue nudge not sent: {}", failure.toString());
            return Set.of();
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void presenceHiddenChanged(ChatPresenceHiddenChanged event) {
        String tenantId = event.tenantId();
        String userId = event.userId();
        if (!registry.isOnline(tenantId, userId)) return;
        if (event.hidden()) {
            justHidden.add(tenantId + ":" + userId);
        } else {
            justHidden.remove(tenantId + ":" + userId);
        }
        boolean staff = subscribers.stream()
                .anyMatch(s -> s.support && s.tenantId().equals(tenantId) && s.userId().equals(userId));
        presenceChanged(tenantId, userId, staff);
    }

    private void leave(Subscriber subscriber) {
        if (!subscribers.remove(subscriber)) return;
        if (registry.leave(subscriber.tenantId(), subscriber.userId())) {
            presenceChanged(subscriber.tenantId(), subscriber.userId(), subscriber.support);
        }
    }

    /** The online people this subscriber may see. */
    private List<Map<String, Object>> online(Subscriber me) {
        Set<String> visible = new HashSet<>(me.contacts);
        if (!me.support) {
            subscribers.stream().filter(s -> s.support && s.tenantId().equals(me.tenantId()))
                    .forEach(s -> visible.add(s.userId()));
        }
        visible.remove(me.userId());
        visible.removeIf(id -> !registry.isOnline(me.tenantId(), id));
        List<Map<String, Object>> online = new ArrayList<>();
        registry.settings(me.tenantId(), visible).forEach((id, settings) -> {
            if (!settings.hidden()) online.add(presence(id, null, settings.lastSeenAt()));
        });
        return online;
    }

    /** When the offline people this subscriber may see were last here, so the client can say "active 2 hours ago". */
    private List<Map<String, Object>> lastSeen(Subscriber me) {
        Set<String> visible = new HashSet<>(me.contacts);
        if (!me.support) {
            moderation.supportStaff(new ChatActor(me.tenantId(), me.userId(), false)).forEach(s -> visible.add(s.userId()));
        }
        visible.remove(me.userId());
        visible.removeIf(id -> registry.isOnline(me.tenantId(), id));
        List<Map<String, Object>> seen = new ArrayList<>();
        registry.settings(me.tenantId(), visible).forEach((id, settings) -> {
            if (!settings.hidden() && settings.lastSeenAt() != null) seen.add(presence(id, null, settings.lastSeenAt()));
        });
        return seen;
    }

    /** At most one {@code presence} frame per user per second; a held one sends the state as it is by then. */
    private void presenceChanged(String tenantId, String userId, boolean staff) {
        String key = tenantId + ":" + userId;
        long now = clock.millis();
        long[] delay = {-1};
        gates.compute(key, (k, gate) -> {
            if (gate != null && gate.pending()) return gate;
            delay[0] = gate == null ? 0 : Math.max(0, gate.sentAt() + PRESENCE_MIN_GAP_MS - now);
            return new Gate(delay[0] == 0 ? now : gate.sentAt(), delay[0] > 0);
        });
        if (delay[0] == 0) {
            publishPresence(tenantId, userId, staff);
        } else if (delay[0] > 0) {
            deferrer.later(() -> {
                gates.put(key, new Gate(clock.millis(), false));
                publishPresence(tenantId, userId, staff);
            }, delay[0]);
        }
    }

    private void publishPresence(String tenantId, String userId, boolean staff) {
        boolean hiding = justHidden.remove(tenantId + ":" + userId);
        List<Subscriber> watchers = subscribers.stream()
                .filter(s -> s.tenantId().equals(tenantId) && !s.userId().equals(userId)
                        && (s.contacts.contains(userId) || (staff && !s.support)))
                .toList();
        if (watchers.isEmpty()) return;
        try {
            ChatPresenceRegistry.Settings settings = registry.settings(tenantId, List.of(userId)).get(userId);
            boolean hidden = settings.hidden();
            if (hidden && !hiding) return;
            Map<String, Object> frame = presence(userId, !hidden && registry.isOnline(tenantId, userId),
                    hidden ? null : settings.lastSeenAt());
            watchers.forEach(watcher -> send(watcher, "presence", frame));
        } catch (RuntimeException failure) {
            LOG.warn("Presence not sent: {}", failure.toString());
        }
    }

    private static Map<String, Object> presence(String userId, Boolean online, Instant lastSeenAt) {
        Map<String, Object> presence = new LinkedHashMap<>();
        presence.put("userId", userId);
        if (online != null) presence.put("online", online);
        presence.put("lastSeenAt", lastSeenAt);
        return presence;
    }

    private boolean isSupport(Caller caller) {
        return permissions.isAllowedAny(caller.authentication(), ChatRealtimeChannel.SUPPORT_PERMISSION, "*");
    }

    private void send(Subscriber subscriber, String type, Object data) {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("topic", TOPIC);
        frame.put("type", type);
        frame.put("data", data);
        subscriber.sink.send(mapper.writeValueAsString(frame));
    }

    private static Deferrer scheduler() {
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "chat-presence");
            thread.setDaemon(true);
            return thread;
        });
        return (task, delayMs) -> executor.schedule(task, delayMs, TimeUnit.MILLISECONDS);
    }
}
