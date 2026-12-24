package com.erg.ergspringboot.lms.internal.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.internal.activity.HomeActivityRollup.Delta;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.AccessScopeAssembler;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** #254: {@code activity:home} sends a follower only the classes in its scope, and only today's point. */
class HomeActivityRealtimeChannelTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
    private final MethodAuthorizationEvaluator permissions = mock(MethodAuthorizationEvaluator.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final HomeActivityRealtimeChannel channel = new HomeActivityRealtimeChannel(permissions, mapper);

    @Test
    void aTeacherGetsOnlyTheClassesTheyTeach() {
        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(true);
        RealtimeSink teacher = mock(RealtimeSink.class);
        RealtimeSink otherTenant = mock(RealtimeSink.class);
        channel.subscribe(caller("tenant-a", List.of(), List.of("class-a")), "home", null, teacher);
        channel.subscribe(caller("tenant-b", List.of("*"), List.of("*")), "home", null, otherTenant);

        channel.push(List.of(
                delta("class-a", "school-1", TODAY, "training", 2, 150.0, 2, 1),
                delta("class-a", "school-1", TODAY, "testing", 1, 0.0, 0, 1),
                delta("class-b", "school-1", TODAY, "training", 5, 400.0, 5, 5),
                delta("class-a", "school-1", TODAY.minusDays(1), "training", 0, 70.0, 1, 0)), TODAY);

        JsonNode frame = mapper.readTree(sent(teacher));
        assertThat(frame.path("topic").asString()).isEqualTo("activity:home");
        assertThat(frame.path("type").asString()).isEqualTo("delta");
        JsonNode data = frame.path("data");
        assertThat(data.path("date").asString()).isEqualTo("2026-12-24");
        assertThat(data.path("hour").asInt()).isEqualTo(9);
        assertThat(data.path("practice").asInt()).isEqualTo(2);
        assertThat(data.path("test").asInt()).isEqualTo(1);
        assertThat(data.path("activeStudents").asInt()).isEqualTo(2);
        assertThat(data.path("scoreSum").asDouble()).isEqualTo(150.0);
        assertThat(data.path("scoredCount").asInt()).isEqualTo(2);
        assertThat(data.path("schools").path("school-1").asInt()).isEqualTo(3);
        verify(otherTenant, never()).send(any());
    }

    @Test
    void theSchoolFilterAndTheSchoolScopeNarrowWhatIsSent() {
        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(true);
        RealtimeSink admin = mock(RealtimeSink.class);
        RealtimeSink principalOfSchool2 = mock(RealtimeSink.class);
        channel.subscribe(caller("tenant-a", List.of("*"), List.of("*")), "home",
                mapper.readTree("{\"schoolId\":\"school-2\"}"), admin);
        channel.subscribe(caller("tenant-a", List.of("school-2"), List.of("*")), "home", null, principalOfSchool2);

        channel.push(List.of(
                delta("class-a", "school-1", TODAY, "training", 4, 0.0, 0, 4),
                delta("class-c", "school-2", TODAY, "training", 1, 90.0, 1, 1)), TODAY);

        for (RealtimeSink sink : List.of(admin, principalOfSchool2)) {
            JsonNode data = mapper.readTree(sent(sink)).path("data");
            assertThat(data.path("practice").asInt()).isEqualTo(1);
            assertThat(data.path("schools").has("school-1")).isFalse();
        }
    }

    @Test
    void aClosedSubscriptionGetsNothingAndACallerWithoutThePermissionIsRefused() {
        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(true);
        RealtimeSink sink = mock(RealtimeSink.class);
        RealtimeSubscription subscription = channel.subscribe(caller("tenant-a", List.of("*"), List.of("*")), "home", null, sink);
        subscription.onClose();
        channel.push(List.of(delta("class-a", "school-1", TODAY, "training", 1, 0.0, 0, 1)), TODAY);
        verify(sink, never()).send(any());

        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(false);
        assertThatThrownBy(() -> channel.subscribe(caller("tenant-a", List.of(), List.of()), "home", null, sink))
                .isInstanceOf(RealtimeRejection.class);
    }

    private static String sent(RealtimeSink sink) {
        ArgumentCaptor<String> frame = ArgumentCaptor.forClass(String.class);
        verify(sink).send(frame.capture());
        return frame.getValue();
    }

    private static Delta delta(String classId, String schoolId, LocalDate day, String kind, int submissions,
                               double scoreSum, int scored, int active) {
        return new Delta("tenant-a", schoolId, classId, day, 9, kind, submissions, scoreSum, scored, active);
    }

    private static Caller caller(String tenant, List<String> schools, List<String> classes) {
        return new Caller(new ErgPrincipal("usr-t", "s-1", tenant, List.of("teacher"),
                List.of("lms.assignment.progress.read"), List.of(), List.of(), "staff", "teacher",
                Map.of(AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS, schools,
                        AccessScopeAssembler.MANAGED_CLASS_IDS, classes)), null);
    }
}
