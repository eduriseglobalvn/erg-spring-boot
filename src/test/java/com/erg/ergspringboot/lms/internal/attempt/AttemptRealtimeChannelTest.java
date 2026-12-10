package com.erg.ergspringboot.lms.internal.attempt;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** BUG-056: one attempt open on two signed-in devices keeps only the newest and flags the teacher. */
class AttemptRealtimeChannelTest {

    private final AttemptRepository attempts = mock(AttemptRepository.class);
    private final LmsAssignmentAccessPolicy policy = mock(LmsAssignmentAccessPolicy.class);
    private final AssignmentProgressRealtimeChannel progress = mock(AssignmentProgressRealtimeChannel.class);
    private final RealtimeSubscription inner = mock(RealtimeSubscription.class);
    private final AttemptRealtimeChannel channel = new AttemptRealtimeChannel(
            attempts, policy, mock(RealtimeHub.class), new ObjectMapper(), progress);
    private final Attempt attempt = new Attempt();

    @BeforeEach
    void setUp() {
        attempt.setId("a1");
        attempt.setTenantId("t1");
        attempt.setStudentId("u1");
        attempt.setStatus("in_progress");
        when(attempts.findByTenantIdAndId("t1", "a1")).thenReturn(Optional.of(attempt));
        when(policy.isOwner(any(), any())).thenReturn(true);
        when(progress.studentJoined(any(), any())).thenReturn(inner);
    }

    @Test
    void openingOnASecondDeviceClosesTheFirstAndFlagsTheTeacher() {
        RealtimeSink phone = mock(RealtimeSink.class);
        RealtimeSink laptop = mock(RealtimeSink.class);
        channel.subscribe(caller("session-phone"), "a1", null, phone);

        channel.subscribe(caller("session-laptop"), "a1", null, laptop);

        verify(phone).send(argThat(frame -> frame.contains("\"taken_over\"")));
        verify(phone).close();
        verify(inner).onClose();
        verify(progress).otherDeviceOpened(attempt);
        verify(laptop, never()).close();
    }

    @Test
    void twoTabsOfOneSessionAreOneDevice() {
        RealtimeSink first = mock(RealtimeSink.class);
        RealtimeSink second = mock(RealtimeSink.class);
        RealtimeSubscription firstTab = channel.subscribe(caller("session-1"), "a1", null, first);
        channel.subscribe(caller("session-1"), "a1", null, second);
        firstTab.onClose();
        channel.subscribe(caller("session-2"), "a1", null, mock(RealtimeSink.class));

        verify(first, never()).close();
        verify(second).close();
        verify(progress).otherDeviceOpened(attempt);
    }

    @Test
    void reopeningAfterTheFirstDeviceLeftIsNotFlagged() {
        RealtimeSubscription first = channel.subscribe(caller("session-1"), "a1", null, mock(RealtimeSink.class));
        first.onClose();
        channel.subscribe(caller("session-2"), "a1", null, mock(RealtimeSink.class));

        verify(progress, never()).otherDeviceOpened(any());
    }

    private static Caller caller(String sessionId) {
        return new Caller(new ErgPrincipal("u1", sessionId, "t1", List.of("student"), List.of(), List.of(), List.of(),
                "student", "user", Map.of()), null);
    }
}
