package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizAttemptGradingService;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptAnswer;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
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
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Teacher live progress: who may follow it, what a row carries, and how a student's presence reaches it. */
class AssignmentProgressRealtimeChannelTest {

    private final AttemptRepository attempts = mock(AttemptRepository.class);
    private final LmsAssignmentAccessPolicy policy = mock(LmsAssignmentAccessPolicy.class);
    private final QuizAttemptGradingService grading = mock(QuizAttemptGradingService.class);
    private final MethodAuthorizationEvaluator permissions = mock(MethodAuthorizationEvaluator.class);
    private final RealtimeHub hub = mock(RealtimeHub.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final Clock clock = mock(Clock.class);
    private final MemoryActivityStore activity = new MemoryActivityStore();
    private final AssignmentProgressRealtimeChannel channel;

    AssignmentProgressRealtimeChannelTest() {
        when(clock.millis()).thenAnswer(call -> now.get());
        when(grading.liveTally(any(), anyMap())).thenReturn(Optional.empty());
        channel = new AssignmentProgressRealtimeChannel(attempts, policy, grading, permissions, hub, mapper, activity, clock);
    }

    /** The store without Postgres: same transitions, rows kept in memory. */
    static final class MemoryActivityStore extends AttemptActivityStore {
        final Map<String, AttemptActivity> rows = new java.util.HashMap<>();

        MemoryActivityStore() {
            super(null, null, null);
        }

        @Override
        public Optional<AttemptActivity> record(Attempt attempt, java.util.function.Consumer<AttemptActivity> change) {
            AttemptActivity row = rows.computeIfAbsent(attempt.getId(), id ->
                    new AttemptActivity(id, "tenant-a", attempt.getAssignmentId(), attempt.getStudentId()));
            change.accept(row);
            List<Map<String, Object>> log = new java.util.ArrayList<>(row.log);
            log.addAll(row.added);
            row.log = log;
            row.added.clear();
            return Optional.of(row);
        }

        @Override
        public Map<String, AttemptActivity> byAssignment(String tenantId, String assignmentId) {
            return Map.copyOf(rows);
        }
    }

    @Test
    void integritySummaryKeepsTheLastReportsKnownCountersClamped() {
        Map<String, Object> old = Map.of("type", "integrity_summary", "result", Map.of("focusLostCount", 9));
        Map<String, Object> last = Map.of("type", "integrity_summary", "result",
                Map.of("focusLostCount", 2, "pasteBlockedCount", -4, "fastAnswerCount", 99_999, "bogus", 7));

        assertThat(AssignmentProgressRealtimeChannel.integritySummary(List.of(old, Map.of("type", "answer"), last)))
                .containsExactly(Map.entry("focusLostCount", 2), Map.entry("pasteBlockedCount", 0),
                        Map.entry("fastAnswerCount", 10_000));
        assertThat(AssignmentProgressRealtimeChannel.integritySummary(List.of(Map.of("type", "answer")))).isNull();
        assertThat(AssignmentProgressRealtimeChannel.integritySummary(null)).isNull();
    }

    @Test
    void secondDeviceFlagSurvivesTheHandInCounters() {
        Attempt attempt = new Attempt();
        attempt.setId("att-dup");
        attempt.setAssignmentId("asg-1");
        attempt.setStudentId("stu-1");

        channel.otherDeviceOpened(attempt);
        channel.integrityReported(attempt, List.of(Map.of("type", "integrity_summary", "result", Map.of("focusLostCount", 3))));
        channel.otherDeviceOpened(attempt);

        assertThat(activity.rows.get("att-dup").integrity())
                .containsEntry("otherDeviceCount", 2).containsEntry("focusLostCount", 3);
    }

    @Test
    void handInCountersWaitForTheCommitAndLandWithTheHandIn() throws Exception {
        Attempt attempt = new Attempt();
        attempt.setId("att-tx");
        attempt.setTenantId("tenant-a");
        attempt.setAssignmentId("asg-1");
        attempt.setStudentId("stu-1");
        attempt.setStatus("submitted");

        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            channel.integrityReported(attempt, List.of(Map.of("type", "integrity_summary", "result", Map.of("focusLostCount", 4))));
            channel.attemptChanged(attempt);
            // Inside the hand-in's transaction nothing is written: that write would take a second pooled connection.
            assertThat(activity.rows).doesNotContainKey("att-tx");
            org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
                    .forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }

        for (int i = 0; i < 100 && !activity.rows.containsKey("att-tx"); i++) Thread.sleep(20);
        assertThat(activity.rows.get("att-tx").integrity()).containsEntry("focusLostCount", 4);
        assertThat(activity.rows.get("att-tx").log()).extracting(entry -> entry.get("t")).contains("submit");
    }

    @Test
    void callerWithoutTheProgressPermissionIsRefusedBeforeAnyRead() {
        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(false);

        assertThatThrownBy(() -> channel.subscribe(teacher(), "asg-1", null, mock(RealtimeSink.class)))
                .isInstanceOfSatisfying(RealtimeRejection.class, rejected -> assertThat(rejected.code()).isEqualTo("FORBIDDEN"));
        verifyNoInteractions(attempts, policy);
    }

    @Test
    void teacherOutsideTheAssignmentScopeSeesNotFound() {
        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(true);
        when(policy.readableAssignment(eq("tenant-a"), eq("asg-1"), any())).thenThrow(new ForbiddenException("out of scope"));
        RealtimeSink sink = mock(RealtimeSink.class);

        assertThatThrownBy(() -> channel.subscribe(teacher(), "asg-1", null, sink))
                .isInstanceOfSatisfying(RealtimeRejection.class, rejected -> assertThat(rejected.code()).isEqualTo("NOT_FOUND"));
        verify(sink, never()).send(anyString());
        verifyNoInteractions(attempts);
    }

    @Test
    void allowedTeacherGetsASnapshotOfRunningAttemptsWithLiveCounts() throws Exception {
        when(permissions.isAllowedAny(any(), any(String[].class))).thenReturn(true);
        Attempt running = attempt("att-1", "in_progress");
        when(attempts.findInProgressByAssignment("tenant-a", "asg-1")).thenReturn(List.of(running));
        when(grading.liveTally(eq("ver-1"), anyMap())).thenReturn(Optional.of(new QuizAttemptGradingService.LiveTally(1, 1, 10, "cw--------")));
        // stu-1 retakes: the running attempt wins over the hand-in; stu-2's hand-in completes the grid.
        Attempt handedInAgain = attempt("att-0", "submitted");
        Attempt other = attempt("att-2", "submitted");
        other.setStudentId("stu-2");
        when(attempts.findLatestHandedInByAssignment(eq("tenant-a"), eq("asg-1"), any())).thenReturn(List.of(handedInAgain, other));
        RealtimeSink sink = mock(RealtimeSink.class);

        RealtimeSubscription subscription = channel.subscribe(teacher(), "asg-1", null, sink);

        assertThat(subscription).isSameAs(RealtimeSubscription.NONE);
        ArgumentCaptor<String> frame = ArgumentCaptor.forClass(String.class);
        verify(sink).send(frame.capture());
        JsonNode sent = mapper.readTree(frame.getValue());
        assertThat(sent.path("topic").asString()).isEqualTo("progress:asg-1");
        assertThat(sent.path("type").asString()).isEqualTo("snapshot");
        JsonNode row = sent.path("data").path("rows").get(0);
        assertThat(row.path("studentId").asString()).isEqualTo("stu-1");
        assertThat(row.path("answered").asInt()).isEqualTo(2);
        assertThat(row.path("correct").asInt()).isEqualTo(1);
        assertThat(row.path("wrong").asInt()).isEqualTo(1);
        assertThat(row.path("total").asInt()).isEqualTo(10);
        assertThat(row.path("marks").asString()).isEqualTo("cw--------");
        assertThat(row.path("connected").asBoolean()).isFalse();
        JsonNode rows = sent.path("data").path("rows");
        assertThat(rows.size()).isEqualTo(2);
        assertThat(rows.get(1).path("studentId").asString()).isEqualTo("stu-2");
        assertThat(rows.get(1).path("status").asString()).isEqualTo("submitted");
    }

    @Test
    void attemptWritesAreLoggedButNotPushedWhileNoTeacherFollows() {
        when(hub.subscriberCount("progress:asg-1")).thenReturn(0);
        when(grading.liveTally(eq("ver-1"), anyMap())).thenReturn(Optional.of(new QuizAttemptGradingService.LiveTally(1, 0, 10, "c---------")));

        channel.attemptChanged(attempt("att-1", "in_progress"));

        verify(hub, never()).publish(anyString(), anyString(), any());
        assertThat(activity.rows.get("att-1").log()).extracting(entry -> entry.get("t"), entry -> entry.get("q"))
                .containsExactly(org.assertj.core.groups.Tuple.tuple("answer", 1));
    }

    @Test
    void attemptWritePublishesTheRowWhenFollowedAndLogsTheHandInOnce() {
        when(hub.subscriberCount("progress:asg-1")).thenReturn(1);
        when(grading.liveTally(eq("ver-1"), anyMap())).thenReturn(Optional.of(new QuizAttemptGradingService.LiveTally(2, 0, 10, "cc--------")));

        channel.attemptChanged(attempt("att-1", "submitted"));
        channel.attemptChanged(attempt("att-1", "submitted"));

        ArgumentCaptor<Object> row = ArgumentCaptor.forClass(Object.class);
        verify(hub, org.mockito.Mockito.times(2)).publish(eq("progress:asg-1"), eq("row"), row.capture());
        assertThat(asRow(row.getValue())).containsEntry("status", "submitted").containsEntry("correct", 2)
                .containsEntry("marks", "cc--------").containsEntry("connected", false);
        assertThat(activity.rows.get("att-1").log()).extracting(entry -> entry.get("t"))
                .containsExactly("answer", "answer", "submit");
    }

    @Test
    void openedTwiceAndLeftTheTabThreeTimesIsCountedSo() throws Exception {
        Attempt running = attempt("att-1", "in_progress");

        RealtimeSubscription first = channel.studentJoined(running, mapper.readTree("{\"index\":0,\"hidden\":false,\"openId\":\"load-1\"}"));
        leaveAndComeBack(first, 2_000);
        // The socket drops and the same page load reconnects: not a new open.
        first.onClose();
        first = channel.studentJoined(running, mapper.readTree("{\"index\":0,\"hidden\":false,\"openId\":\"load-1\"}"));
        leaveAndComeBack(first, 3_000);
        // pagehide: the hide that comes with closing the page is not a tab leave.
        first.onMessage("presence", mapper.readTree("{\"index\":0,\"hidden\":true,\"leaving\":true}"));
        first.onClose();

        RealtimeSubscription second = channel.studentJoined(running, mapper.readTree("{\"index\":0,\"hidden\":false,\"openId\":\"load-2\"}"));
        leaveAndComeBack(second, 5_000);

        AttemptActivity counted = activity.rows.get("att-1");
        assertThat(counted.opens()).isEqualTo(2);
        assertThat(counted.tabLeaves()).isEqualTo(3);
        assertThat(counted.awayMs()).isEqualTo(10_000);
        assertThat(counted.hiddenSince()).isNull();
        assertThat(lastPublished()).containsEntry("opens", 2).containsEntry("tabLeaves", 3).containsEntry("leftAt", null);
        assertThat(counted.log()).extracting(entry -> entry.get("t")).containsExactly(
                "open", "hide", "back", "drop", "hide", "back", "close", "open", "hide", "back");
    }

    @Test
    void aLeaveGoingOnShowsWhenItStarted() throws Exception {
        RealtimeSubscription page = channel.studentJoined(attempt("att-1", "in_progress"),
                mapper.readTree("{\"index\":0,\"hidden\":false,\"openId\":\"load-1\"}"));
        now.addAndGet(5_000);
        Instant left = Instant.ofEpochMilli(now.get());

        page.onMessage("presence", mapper.readTree("{\"index\":0,\"hidden\":true}"));

        assertThat(lastPublished()).containsEntry("leftAt", left.toString()).containsEntry("tabLeaves", 0);
    }

    @Test
    void theRowCarriesTheRuntimeQuestionAndOnlyAKnownDeviceIsStored() throws Exception {
        RealtimeSubscription page = channel.studentJoined(attempt("att-1", "in_progress"),
                mapper.readTree("{\"index\":2,\"question\":\"q-7\",\"hidden\":false,\"openId\":\"load-1\",\"device\":\"phone\"}"));
        assertThat(lastPublished()).containsEntry("index", 2).containsEntry("question", "q-7");
        assertThat(activity.rows.get("att-1").device()).isEqualTo("phone");
        assertThat(activity.rows.get("att-1").log().getFirst()).containsEntry("t", "open").containsEntry("d", "phone");
        page.onMessage("presence", mapper.readTree("{\"index\":2,\"hidden\":true,\"leaving\":true}"));
        page.onClose();

        channel.studentJoined(attempt("att-1", "in_progress"),
                mapper.readTree("{\"index\":0,\"hidden\":false,\"openId\":\"load-2\",\"device\":\"Mozilla/5.0 (iPhone)\"}"));
        assertThat(activity.rows.get("att-1").device()).isEqualTo("phone");
        assertThat(activity.rows.get("att-1").log().getLast()).containsEntry("t", "open").doesNotContainKey("d");
    }

    @Test
    void aBurstOfAnswerWritesIsGradedAndPushedOnceWithTheLatestAnswers() {
        List<Runnable> queued = new java.util.ArrayList<>();
        AssignmentProgressRealtimeChannel deferred = new AssignmentProgressRealtimeChannel(attempts, policy, grading,
                permissions, hub, mapper, activity, clock, (task, delayMs) -> queued.add(task), null);
        when(hub.subscriberCount("progress:asg-1")).thenReturn(1);
        Attempt first = attempt("att-1", "in_progress");
        Attempt last = attempt("att-1", "in_progress");
        last.setAnswers(Map.of("q1", answer("b"), "q2", answer("a"), "q3", answer("c")));

        deferred.attemptChanged(first);
        deferred.attemptChanged(attempt("att-1", "in_progress"));
        deferred.attemptChanged(last);
        assertThat(queued).hasSize(1);
        verify(hub, never()).publish(anyString(), anyString(), any());

        queued.getFirst().run();
        assertThat(lastPublished()).containsEntry("answered", 3);
        verify(hub, org.mockito.Mockito.times(1)).publish(eq("progress:asg-1"), eq("row"), any());

        // The hand-in is not held back behind a pending flush.
        deferred.attemptChanged(attempt("att-1", "in_progress"));
        deferred.attemptChanged(attempt("att-1", "submitted"));
        assertThat(queued).hasSize(3);
    }

    private void leaveAndComeBack(RealtimeSubscription page, long awayMs) throws Exception {
        now.addAndGet(5_000);
        page.onMessage("presence", mapper.readTree("{\"index\":0,\"hidden\":true}"));
        now.addAndGet(awayMs);
        page.onMessage("presence", mapper.readTree("{\"index\":0,\"hidden\":false}"));
    }

    @Test
    void studentPresenceIsPushedOnJoinHideAndLeaveButThrottledInBetween() throws Exception {
        Attempt running = attempt("att-1", "in_progress");

        RealtimeSubscription presence = channel.studentJoined(running, mapper.readTree("{\"index\":3,\"hidden\":false}"));
        Map<String, Object> joined = lastPublished();
        assertThat(joined).containsEntry("connected", true).containsEntry("index", 3).containsEntry("hidden", false);

        clearInvocations(hub);
        now.addAndGet(200);
        presence.onMessage("presence", mapper.readTree("{\"index\":4,\"hidden\":false}"));
        verify(hub, never()).publish(anyString(), anyString(), any());

        presence.onMessage("presence", mapper.readTree("{\"index\":4,\"hidden\":true}"));
        assertThat(lastPublished()).containsEntry("hidden", true).containsEntry("index", 4);

        clearInvocations(hub);
        presence.onMessage("presence", mapper.readTree("{\"index\":-5,\"hidden\":true}"));
        now.addAndGet(5_000);
        presence.onMessage("presence", mapper.readTree("{\"index\":9999,\"hidden\":true}"));
        assertThat(lastPublished()).containsEntry("index", 4);

        presence.onClose();
        assertThat(lastPublished()).containsEntry("connected", false).containsEntry("studentId", "stu-1");
    }

    @Test
    void secondTabKeepsTheStudentConnectedUntilBothClose() throws Exception {
        Attempt running = attempt("att-1", "in_progress");
        RealtimeSubscription first = channel.studentJoined(running, null);
        RealtimeSubscription second = channel.studentJoined(running, null);
        clearInvocations(hub);

        first.onClose();
        verify(hub, never()).publish(anyString(), anyString(), any());
        second.onClose();
        assertThat(lastPublished()).containsEntry("connected", false);
    }

    private Map<String, Object> lastPublished() {
        ArgumentCaptor<Object> row = ArgumentCaptor.forClass(Object.class);
        verify(hub, org.mockito.Mockito.atLeastOnce()).publish(eq("progress:asg-1"), eq("row"), row.capture());
        return asRow(row.getAllValues().get(row.getAllValues().size() - 1));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asRow(Object value) {
        return (Map<String, Object>) value;
    }

    private static Caller teacher() {
        return new Caller(new ErgPrincipal("usr-t", "s-1", "tenant-a", List.of("teacher"),
                List.of("lms.assignment.progress.read"), List.of(), List.of(), "staff", "teacher", Map.of()), null);
    }

    private static Attempt attempt(String id, String status) {
        Attempt attempt = new Attempt();
        attempt.setId(id);
        attempt.setTenantId("tenant-a");
        attempt.setAssignmentId("asg-1");
        attempt.setStudentId("stu-1");
        attempt.setStatus(status);
        attempt.setQuizVersionId("ver-1");
        attempt.setTotalQuestions(10);
        attempt.setAnswers(Map.of("q1", answer("b"), "q2", answer("a")));
        return attempt;
    }

    private static AttemptAnswer answer(String choiceId) {
        AttemptAnswer answer = new AttemptAnswer();
        answer.setAnswer(Map.of("choiceId", choiceId));
        return answer;
    }
}
