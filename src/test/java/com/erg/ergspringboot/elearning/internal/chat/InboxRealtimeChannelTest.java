package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The inbox: who is online for whom, and the "new message" nudge. a and b are classmates; x is in another class. */
class InboxRealtimeChannelTest {

    private final ChatService chat = mock(ChatService.class);
    private final ChatModerationService moderation = mock(ChatModerationService.class);
    private final ChatAccessPolicy policy = mock(ChatAccessPolicy.class);
    private final MethodAuthorizationEvaluator permissions = mock(MethodAuthorizationEvaluator.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final Clock clock = mock(Clock.class);
    private final Set<String> hidden = new HashSet<>();
    private final Set<String> support = new HashSet<>(Set.of("it"));
    private final List<Runnable> deferred = new ArrayList<>();
    private final MemoryRegistry registry;
    private final InboxRealtimeChannel channel;

    InboxRealtimeChannelTest() {
        when(clock.millis()).thenAnswer(call -> now.get());
        when(permissions.isAllowedAny(any(), any(String[].class))).thenAnswer(call ->
                support.contains(((Authentication) call.getArgument(0)).getName()));
        when(policy.contacts(anyString(), anyString())).thenReturn(List.of());
        when(policy.contacts("t", "a")).thenReturn(List.of(contact("b")));
        when(policy.contacts("t", "b")).thenReturn(List.of(contact("a")));
        registry = new MemoryRegistry(clock, hidden);
        channel = new InboxRealtimeChannel(registry, chat, moderation, policy, permissions, mapper, clock,
                (task, delayMs) -> deferred.add(task));
    }

    /** The registry without Postgres. */
    static final class MemoryRegistry extends ChatPresenceRegistry {
        private final Map<String, Instant> lastSeen = new HashMap<>();
        private final Set<String> hidden;
        private final Clock clock;

        MemoryRegistry(Clock clock, Set<String> hidden) {
            super(null, mock(PlatformTransactionManager.class), clock);
            this.clock = clock;
            this.hidden = hidden;
        }

        @Override
        Map<String, Settings> settings(String tenantId, Collection<String> userIds) {
            return userIds.stream().distinct().collect(Collectors.toMap(id -> id,
                    id -> new Settings(hidden.contains(id), lastSeen.get(id))));
        }

        @Override
        void saveLastSeen(String tenantId, String userId) {
            lastSeen.put(userId, Instant.ofEpochMilli(clock.millis()));
        }
    }

    private static ChatContact contact(String userId) {
        return new ChatContact(userId, userId, "STUDENT", "9A1", "9A1");
    }

    private static Caller caller(String userId) {
        return caller("t", userId);
    }

    private static Caller caller(String tenantId, String userId) {
        ErgPrincipal principal = ErgPrincipal.authenticated(userId, "sid-" + userId, tenantId, List.of(), List.of(), List.of(),
                List.of(), "user", "user", Map.of());
        return new Caller(principal, new UsernamePasswordAuthenticationToken(userId, "", List.of()));
    }

    private final class Tab {
        final List<JsonNode> frames = new ArrayList<>();
        final RealtimeSubscription subscription;

        Tab(String userId) {
            this("t", userId);
        }

        Tab(String tenantId, String userId) {
            RealtimeSink sink = mock(RealtimeSink.class);
            doAnswer(call -> frames.add(mapper.readTree(call.<String>getArgument(0)))).when(sink).send(anyString());
            subscription = channel.subscribe(caller(tenantId, userId), "me", null, sink);
        }

        List<JsonNode> data(String type) {
            return frames.stream().filter(f -> f.path("type").asString("").equals(type)).map(f -> f.path("data")).toList();
        }

        List<String> presence() {
            return data("presence").stream()
                    .map(d -> d.path("userId").asString("") + (d.path("online").asBoolean(false) ? "+" : "-")).toList();
        }

        List<String> snapshot() {
            List<String> ids = new ArrayList<>();
            data("snapshot").getFirst().path("online").forEach(n -> ids.add(n.path("userId").asString("")));
            return ids;
        }
    }

    private void later(long ms) {
        now.addAndGet(ms);
        List<Runnable> due = new ArrayList<>(deferred);
        deferred.clear();
        due.forEach(Runnable::run);
    }

    /** erg-system#698: a room left open kept saying "locked" after the teacher had opened it. */
    @Test
    void aLockIsToldToTheTeachersStudentsAndAnAdminsToEveryone() {
        when(policy.contacts("t", "c")).thenReturn(List.of(contact("teacher")));
        Tab student = new Tab("c");
        Tab elsewhere = new Tab("a");
        Tab staff = new Tab("it");
        Tab otherTenant = new Tab("t2", "c");

        channel.peerLockChanged(new ChatPeerLockChanged("t", "teacher"));
        assertThat(student.data("locks")).hasSize(1);
        assertThat(elsewhere.data("locks")).isEmpty();

        channel.peerLockChanged(new ChatPeerLockChanged("t", null));
        assertThat(student.data("locks")).hasSize(2);
        assertThat(elsewhere.data("locks")).hasSize(1);
        assertThat(staff.data("locks")).isEmpty();
        assertThat(otherTenant.data("locks")).isEmpty();
    }

    @Test
    void onlyTheMeKeyExists() {
        assertThatThrownBy(() -> channel.subscribe(caller("a"), "b", null, mock(RealtimeSink.class)))
                .isInstanceOf(RealtimeRejection.class);
        assertThat(registry.isOnline("t", "a")).isFalse();
    }

    @Test
    void secondTabCloseKeepsUserOnline() {
        Tab b = new Tab("b");
        Tab first = new Tab("a");
        Tab second = new Tab("a");
        later(1_000);

        first.subscription.onClose();
        later(1_000);
        assertThat(b.presence()).containsExactly("a+");

        second.subscription.onClose();
        later(1_000);
        assertThat(b.presence()).containsExactly("a+", "a-");
        assertThat(b.data("presence").getLast().path("lastSeenAt").asString("")).isNotEmpty();
    }

    @Test
    void presenceIsSentAtMostOncePerSecondAndEndsOnTheLatestState() {
        Tab b = new Tab("b");
        Tab a = new Tab("a");
        a.subscription.onClose();
        Tab again = new Tab("a");
        again.subscription.onClose();
        assertThat(b.presence()).containsExactly("a+");

        later(1_000);
        assertThat(b.presence()).containsExactly("a+", "a-");
    }

    @Test
    void snapshotTellsWhenAnOfflineContactWasLastSeen() {
        Tab b = new Tab("b");
        b.subscription.onClose();
        List<String> seen = new ArrayList<>();
        new Tab("a").data("snapshot").getFirst().path("lastSeen").forEach(n -> seen.add(n.path("userId").asString("")));
        assertThat(seen).containsExactly("b");
    }

    @Test
    void hiddenUserNeverAppearsOnline() {
        hidden.add("a");
        Tab early = new Tab("b");
        Tab a = new Tab("a");
        assertThat(a.snapshot()).containsExactly("b");
        assertThat(new Tab("b").snapshot()).isEmpty();
        a.subscription.onClose();
        later(1_000);

        assertThat(early.presence()).isEmpty();
    }

    @Test
    void presenceOnlyGoesToContacts() {
        Tab stranger = new Tab("x");
        Tab b = new Tab("b");
        new Tab("a");

        assertThat(b.presence()).containsExactly("a+");
        assertThat(stranger.presence()).isEmpty();
        assertThat(stranger.snapshot()).isEmpty();
    }

    @Test
    void onlineSupportStaffAreSeenByEveryoneElse() {
        Tab early = new Tab("x");
        new Tab("it");

        assertThat(early.presence()).containsExactly("it+");
        assertThat(new Tab("a").snapshot()).containsExactly("it");
    }

    @Test
    void hidingWhileOnlineSaysOfflineAtOnceAndShowingAgainSaysOnline() {
        Tab b = new Tab("b");
        Tab a = new Tab("a");
        later(1_000);

        hidden.add("a");
        channel.presenceHiddenChanged(new ChatPresenceHiddenChanged("t", "a", true));
        assertThat(b.presence()).containsExactly("a+", "a-");
        assertThat(b.data("presence").getLast().path("lastSeenAt").isNull()).isTrue();

        later(1_000);
        a.subscription.onClose();
        later(1_000);
        assertThat(b.presence()).as("a hidden user's disconnect is not announced").containsExactly("a+", "a-");

        new Tab("a");
        hidden.remove("a");
        channel.presenceHiddenChanged(new ChatPresenceHiddenChanged("t", "a", false));
        later(1_000);
        assertThat(b.presence()).containsExactly("a+", "a-", "a+");
    }

    @Test
    void hidingWithinASecondOfComingOnlineIsStillAnnounced() {
        Tab b = new Tab("b");
        new Tab("a");

        hidden.add("a");
        channel.presenceHiddenChanged(new ChatPresenceHiddenChanged("t", "a", true));
        later(1_000);

        assertThat(b.presence()).containsExactly("a+", "a-");
    }

    @Test
    void hidingWhileOfflineSaysNothing() {
        Tab b = new Tab("b");

        hidden.add("a");
        channel.presenceHiddenChanged(new ChatPresenceHiddenChanged("t", "a", true));

        assertThat(b.presence()).isEmpty();
    }

    private static ChatMessageSent sent(String... recipients) {
        MessageView message = new MessageView("m1", "c1", "a", "hi", List.of(), List.of(), null, 0, false, Instant.EPOCH);
        return new ChatMessageSent("t", "c1", message, Arrays.asList(recipients));
    }

    @Test
    void inboxGetsConversationFrameOnNewMessage() {
        Tab a = new Tab("a");
        Tab b = new Tab("b");
        Tab stranger = new Tab("x");

        channel.messageSent(sent("b"));

        JsonNode frame = b.data("conversation").getFirst();
        assertThat(frame.path("conversationId").asString("")).isEqualTo("c1");
        assertThat(frame.path("lastMessage").path("id").asString("")).isEqualTo("m1");
        assertThat(frame.path("unreadDelta").asInt(0)).isEqualTo(1);
        assertThat(a.data("conversation")).isEmpty();
        assertThat(stranger.data("conversation")).isEmpty();
    }

    private static ChatMessageSent sentBy(String sender, String... recipients) {
        MessageView message = new MessageView("m1", "c1", sender, "hi", List.of(), List.of(), null, 0, false, Instant.EPOCH);
        return new ChatMessageSent("t", "c1", message, Arrays.asList(recipients));
    }

    /** A student writes into a ticket nobody has picked up: the support queue refreshes for staff of that tenant only. */
    @Test
    void unclaimedTicketNudgesSupportStaffOfTheSameTenant() {
        support.add("it2");
        when(moderation.unclaimedTicketAudience("t", "c1")).thenReturn(Set.of("it", "it2"));
        Tab it = new Tab("it");
        Tab it2 = new Tab("it2");
        Tab otherTenantIt = new Tab("t2", "it");
        Tab classmate = new Tab("b");
        Tab stranger = new Tab("x");
        Tab teacher = new Tab("teacher");

        channel.messageSent(sent());

        for (Tab staff : List.of(it, it2)) {
            JsonNode frame = staff.data("conversation").getFirst();
            assertThat(frame.path("conversationId").asString("")).isEqualTo("c1");
            assertThat(frame.path("unreadDelta").asInt(-1)).as("not a participant: nothing unread").isZero();
        }
        assertThat(otherTenantIt.data("conversation")).isEmpty();
        assertThat(classmate.data("conversation")).isEmpty();
        assertThat(stranger.data("conversation")).isEmpty();
        assertThat(teacher.data("conversation")).isEmpty();
    }

    @Test
    void claimedTicketOnlyReachesItsParticipants() {
        support.add("it2");
        when(moderation.unclaimedTicketAudience("t", "c1")).thenReturn(Set.of());
        Tab handler = new Tab("it");
        Tab other = new Tab("it2");

        channel.messageSent(sent("it"));

        assertThat(handler.data("conversation")).singleElement()
                .satisfies(f -> assertThat(f.path("unreadDelta").asInt(0)).isEqualTo(1));
        assertThat(other.data("conversation")).isEmpty();
    }

    @Test
    void senderAndParticipantsGetNoDuplicateFrame() {
        support.add("it2");
        when(moderation.unclaimedTicketAudience("t", "c1")).thenReturn(Set.of("it", "it2"));
        Tab sender = new Tab("it");
        Tab recipient = new Tab("it2");

        channel.messageSent(sentBy("it", "it2"));

        assertThat(sender.data("conversation")).isEmpty();
        assertThat(recipient.data("conversation")).singleElement()
                .satisfies(f -> assertThat(f.path("unreadDelta").asInt(0)).isEqualTo(1));
    }

    /** Only new subscriptions: an open socket keeps the permissions of its handshake (see the channels). */
    @Test
    void revokedStaffCannotOpenANewSubscription() {
        // As ChatService decides it: the STAFF participant row of "it" counts only while still support staff.
        doAnswer(call -> {
            ChatActor actor = call.getArgument(0);
            if (!actor.supportStaff()) throw new ResourceNotFoundException("Conversation was not found.");
            return null;
        }).when(chat).requireReadable(any(), anyString());
        support.remove("it");

        Tab it = new Tab("it");
        channel.messageSent(sent("it"));
        ChatRealtimeChannel conversation = new ChatRealtimeChannel(chat, permissions, mock(RealtimeHub.class), clock);

        assertThat(it.data("conversation")).isEmpty();
        assertThatThrownBy(() -> conversation.subscribe(caller("it"), "c1", null, mock(RealtimeSink.class)))
                .isInstanceOf(RealtimeRejection.class);
    }
}
