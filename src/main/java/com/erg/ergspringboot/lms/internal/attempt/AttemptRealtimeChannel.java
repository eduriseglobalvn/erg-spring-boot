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
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Topic {@code attempt:<attemptId>}, followed only by the student who owns the attempt. It carries
 * {@code deadline {deadlineAt}} (null = no limit): once on subscribe, then whenever the teacher changes the timing.
 * The server still decides expiry; this only keeps the countdown on screen right. The player sends
 * {@code presence {index, hidden}} here; see {@link AssignmentProgressRealtimeChannel}. Nothing about correctness is
 * ever sent on this topic.
 */
@Component
public class AttemptRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "attempt";
    static final String DEADLINE = "deadline";

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final RealtimeHub hub;
    private final ObjectMapper mapper;
    private final AssignmentProgressRealtimeChannel progress;
    private final AttemptDeadlinePolicy deadlines = new AttemptDeadlinePolicy(Duration.ZERO);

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
            frame.put("type", DEADLINE);
            frame.put("data", deadline(deadlines.effectiveDeadline(attempt, assignment)));
            sink.send(mapper.writeValueAsString(frame));
            // The open subscription is the student's presence on the exam; its messages and close feed the teacher.
            return progress.studentJoined(attempt, data);
        }
        return RealtimeSubscription.NONE;
    }

    /** Pushes the deadline in force to every running attempt of {@code assignment}, after the current commit. */
    public void timingChanged(String tenantId, Assignment assignment) {
        for (Attempt attempt : attempts.findInProgressByAssignment(tenantId, assignment.getId())) {
            hub.publishAfterCommit(PREFIX + ":" + attempt.getId(), DEADLINE,
                    deadline(deadlines.effectiveDeadline(attempt, assignment)));
        }
    }

    private static Map<String, Object> deadline(OffsetDateTime at) {
        Map<String, Object> data = new HashMap<>();
        data.put("deadlineAt", at == null ? null : at.toString());
        return data;
    }
}
