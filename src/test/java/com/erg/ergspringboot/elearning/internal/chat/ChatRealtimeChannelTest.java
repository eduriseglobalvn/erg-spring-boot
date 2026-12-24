package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReactionView;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** The open conversation: who may follow it, typing, and the frames for messages, read state and hearts. */
class ChatRealtimeChannelTest {

    private final ChatService chat = mock(ChatService.class);
    private final MethodAuthorizationEvaluator permissions = mock(MethodAuthorizationEvaluator.class);
    private final RealtimeHub hub = mock(RealtimeHub.class);
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final Clock clock = mock(Clock.class);
    private final ChatRealtimeChannel channel;

    ChatRealtimeChannelTest() {
        when(clock.millis()).thenAnswer(call -> now.get());
        channel = new ChatRealtimeChannel(chat, permissions, hub, clock);
    }

    private static Caller caller(String userId) {
        return new Caller(ErgPrincipal.authenticated(userId, "sid-" + userId, "t", List.of(), List.of(), List.of(),
                List.of(), "user", "user", Map.of()), null);
    }

    private RealtimeSubscription subscribe(String userId) {
        return channel.subscribe(caller(userId), "c1", null, mock(RealtimeSink.class));
    }

    @Test
    void chatSubscribeRejectsNonParticipant() {
        doThrow(new ResourceNotFoundException("Conversation was not found."))
                .when(chat).requireReadable(eq(new ChatActor("t", "x", false)), eq("c1"));

        assertThatThrownBy(() -> subscribe("x"))
                .isInstanceOfSatisfying(RealtimeRejection.class,
                        rejected -> org.assertj.core.api.Assertions.assertThat(rejected.code()).isEqualTo("NOT_FOUND"));
    }

    @Test
    void typingIsThrottledToOnePerTwoSeconds() {
        RealtimeSubscription tab = subscribe("a");
        RealtimeSubscription otherTab = subscribe("a");

        tab.onMessage("typing", null);
        now.addAndGet(1_999);
        otherTab.onMessage("typing", null);
        tab.onMessage("other", null);
        verify(hub, times(1)).publish("chat:c1", "typing", Map.of("userId", "a"));

        now.addAndGet(1);
        tab.onMessage("typing", null);
        verify(hub, times(2)).publish(anyString(), eq("typing"), any());
    }

    @Test
    void eventsBecomeFramesOnTheConversationTopic() {
        MessageView message = new MessageView("m1", "c1", "a", "hi", List.of(), List.of(), null, 0, false, Instant.EPOCH);

        channel.messageSent(new ChatMessageSent("t", "c1", message, List.of("b")));
        channel.messageRead(new ChatMessageRead("t", "c1", "b", "m1"));
        channel.reactionChanged(new ChatReactionChanged("t", "c1", "m1", "b", 1, true, List.of(new ReactionView("\uD83D\uDC4D", 1)), "\uD83D\uDC4D"));

        verify(hub).publish("chat:c1", "message", message);
        verify(hub).publish("chat:c1", "read", Map.of("userId", "b", "messageId", "m1"));
        verify(hub).publish("chat:c1", "reaction", Map.of("messageId", "m1", "heartCount", 1, "userId", "b", "on", true,
                "reactions", List.of(new ReactionView("\uD83D\uDC4D", 1)), "emoji", "\uD83D\uDC4D"));
    }
}
