package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Topic {@code attempt:<attemptId>}, followed only by the student who owns the attempt. It carries
 * {@code timing {deadlineAt, durationMinutes}}: once on subscribe, then whenever the teacher changes the timing.
 * {@code deadlineAt} null = no limit. {@code durationMinutes} is the assignment's own minutes as they are now (null or
 * 0 = none), so the player can tell a due date from a clock and a test keeps its quiz clock.
 * The server still decides expiry; this only keeps the countdown on screen right. The player sends
 * {@code presence {index, hidden}} here; see {@link AssignmentProgressRealtimeChannel}. Nothing about correctness is
 * ever sent on this topic.
 */
@Component
public class AttemptRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "attempt";
    // Not "deadline": apps already installed replace a test's quiz clock with any deadline frame (#697).
    static final String TIMING = "timing";
    static final String TAKEN_OVER = "taken_over";
    static final String TAKEN_OVER_MESSAGE = "Bài này vừa được mở trên một thiết bị khác. "
            + "Em chỉ nên làm tiếp trên một máy, nộp ở máy nào thì tính bài ở máy đó. "
            + "Giáo viên sẽ thấy cảnh báo làm hộ.";

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final RealtimeHub hub;
    private final ObjectMapper mapper;
    private final AssignmentProgressRealtimeChannel progress;
    private final AttemptDeadlinePolicy deadlines = new AttemptDeadlinePolicy(Duration.ZERO);
    // shortcut: one server instance holds every socket; move to the hub's shared state if the API ever scales out.
    private final Map<String, Holder> holders = new ConcurrentHashMap<>();

    // @Lazy: the hub collects every channel, this channel publishes through the hub.
    public AttemptRealtimeChannel(AttemptRepository attempts, LmsAssignmentAccessPolicy policy, @Lazy RealtimeHub hub,
                                  ObjectMapper mapper, AssignmentProgressRealtimeChannel progress) {
        this.attempts = attempts;
        this.policy = policy;
        this.hub = hub;
        this.mapper = mapper;
        this.progress = progress;
    }

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String attemptId, JsonNode data, RealtimeSink sink) {
        // The socket thread carries no tenant, and without one the row policy hides every attempt from the app role.
        try (TenantContext.Scope ignored = TenantContext.scope(
                TenantContext.of(caller.principal().tenantId(), caller.principal().userId(), "elearning"))) {
            return open(caller, attemptId, data, sink);
        }
    }

    private RealtimeSubscription open(Caller caller, String attemptId, JsonNode data, RealtimeSink sink) {
        String tenantId = caller.principal().tenantId();
        UserAccessContext access = new UserAccessContext(caller.principal().userId(), tenantId, List.of(), List.of(), null, null);
        Attempt attempt = attempts.findByTenantIdAndId(tenantId, attemptId)
                .filter(found -> policy.isOwner(found, access))
                .orElseThrow(() -> new RealtimeRejection("NOT_FOUND", "Attempt not found"));
        if ("in_progress".equalsIgnoreCase(attempt.getStatus())) {
            // Self-practice has no assignment and so no deadline.
            Assignment assignment = attempt.getAssignmentId() == null ? new Assignment() : policy.assignment(tenantId, attempt.getAssignmentId());
            Map<String, Object> frame = new HashMap<>();
            frame.put("topic", PREFIX + ":" + attemptId);
            frame.put("type", TIMING);
            frame.put("data", timing(attempt, assignment));
            sink.send(mapper.writeValueAsString(frame));
            // The open subscription is the student's presence on the exam; its messages and close feed the teacher.
            return hold(attempt, caller.principal().sessionId(), sink, progress.studentJoined(attempt, data));
        }
        return RealtimeSubscription.NONE;
    }

    /** Pushes {@code timing} (deadline in force, own minutes) to the running attempts of {@code assignment} after commit. */
    public void timingChanged(String tenantId, Assignment assignment) {
        for (Attempt attempt : attempts.findInProgressByAssignment(tenantId, assignment.getId())) {
            hub.publishAfterCommit(PREFIX + ":" + attempt.getId(), TIMING, timing(attempt, assignment));
        }
    }

    /**
     * One attempt open on two signed-in devices is someone else doing it (BUG-056): the newest open wins, the older one
     * is told why and its live subscription ends (the exam itself stays open there),
     * and the teacher's progress view gets the flag. Tabs of one session are one device.
     */
    private RealtimeSubscription hold(Attempt attempt, String sessionId, RealtimeSink sink, RealtimeSubscription inner) {
        Holder mine = new Holder(sessionId, sink, inner);
        Holder before = holders.put(attempt.getId(), mine);
        if (before != null && sessionId != null && before.sessionId() != null && !before.sessionId().equals(sessionId)) {
            Map<String, Object> frame = new HashMap<>();
            frame.put("topic", PREFIX + ":" + attempt.getId());
            frame.put("type", TAKEN_OVER);
            frame.put("data", Map.of("message", TAKEN_OVER_MESSAGE));
            before.sink().send(mapper.writeValueAsString(frame));
            before.sink().close();
            before.inner().onClose(); // a server-side close skips onClose, and presence counts the socket
            progress.otherDeviceOpened(attempt);
        }
        return new RealtimeSubscription() {
            @Override
            public void onMessage(String type, JsonNode message) {
                inner.onMessage(type, message);
            }

            @Override
            public void onClose() {
                holders.remove(attempt.getId(), mine);
                inner.onClose();
            }
        };
    }

    private record Holder(String sessionId, RealtimeSink sink, RealtimeSubscription inner) {
        Holder {
            Objects.requireNonNull(sink);
        }
    }

    private Map<String, Object> timing(Attempt attempt, Assignment assignment) {
        OffsetDateTime at = deadlines.effectiveDeadline(attempt, assignment);
        Map<String, Object> data = new HashMap<>();
        data.put("deadlineAt", at == null ? null : at.toString());
        data.put("durationMinutes", assignment.getMaxDurationMinutes());
        return data;
    }
}
