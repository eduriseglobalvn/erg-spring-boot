package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StudentRealtimeChannelTest {

    private final StudentRealtimeChannel channel = new StudentRealtimeChannel();
    private final Caller caller = new Caller(new ErgPrincipal("login-1", "s-1", "erg", List.of("student"), List.of(),
            List.of(), List.of("lms"), "erg", "student", Map.of()), null);

    @Test
    void learnerFollowsOwnTopic() {
        assertThat(channel.subscribe(caller, "login-1", null, null)).isSameAs(RealtimeSubscription.NONE);
    }

    @Test
    void anotherLearnersTopicIsRefused() {
        assertThatThrownBy(() -> channel.subscribe(caller, "login-2", null, null)).isInstanceOf(RealtimeRejection.class);
    }
}
