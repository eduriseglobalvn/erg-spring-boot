package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizAttemptGradingService;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptAnswer;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.AccessScopeAssembler;
import com.erg.ergspringboot.platform.security.AuthorizationCapabilityPolicy;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Topic {@code progress:<assignmentId>}: the teacher's live view of an assignment. Readers need the same permission
 * and class scope as the progress query. Frames: {@code snapshot {rows}} on subscribe (every running attempt, plus
 * the latest hand-in of every other student), then
 * {@code row} with the fields that changed for one student; the client merges rows by {@code studentId}.
 *
 * <p>Presence: a student's player follows {@code attempt:<id>} for as long as the exam is open, so an open
 * subscription means "on the exam" and its close (tab closed, or a dead link reaped by the hub within 80 s) means
 * "left". The player also sends {@code presence {index, hidden}} on question change and tab hide/show. Idle is decided
 * by the client from {@code lastActivityAt}. Correct/wrong counts and the per-question {@code marks} go to this topic only, never to the student's.
 *
 * <p>shortcut: presence lives in this JVM, like the hub's subscribers; with several backend instances it needs the
 * same shared pub/sub.
 */
@Component
public class AssignmentProgressRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "progress";
    static final String SNAPSHOT = "snapshot";
    static final String ROW = "row";
    private static final int MAX_INDEX = 1_000;
    private static final long PRESENCE_MIN_GAP_MS = 1_000;
    private static final Logger log = LoggerFactory.getLogger(AssignmentProgressRealtimeChannel.class);

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final QuizAttemptGradingService grading;
    private final MethodAuthorizationEvaluator permissions;
    private final RealtimeHub hub;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Map<String, Presence> presence = new ConcurrentHashMap<>();

    // @Lazy: the hub collects every channel, this channel publishes through the hub.
    @Autowired // two constructors: Spring needs to be told which one
    public AssignmentProgressRealtimeChannel(AttemptRepository attempts, LmsAssignmentAccessPolicy policy,
                                             QuizAttemptGradingService grading, MethodAuthorizationEvaluator permissions,
                                             @Lazy RealtimeHub hub, ObjectMapper mapper) {
        this(attempts, policy, grading, permissions, hub, mapper, Clock.systemUTC());
    }

    AssignmentProgressRealtimeChannel(AttemptRepository attempts, LmsAssignmentAccessPolicy policy,
                                      QuizAttemptGradingService grading, MethodAuthorizationEvaluator permissions,
                                      RealtimeHub hub, ObjectMapper mapper, Clock clock) {
        this.attempts = attempts;
        this.policy = policy;
        this.grading = grading;
        this.permissions = permissions;
        this.hub = hub;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String assignmentId, JsonNode data, RealtimeSink sink) {
        ErgPrincipal principal = caller.principal();
        if (principal == null || !permissions.isAllowedAny(caller.authentication(),
                "lms.assignment.progress.read", "lms.grade.read", "lms.manage", "*")) {
            throw new RealtimeRejection("FORBIDDEN", "Not allowed to follow this assignment");
        }
        String tenantId = principal.tenantId();
        // Socket threads carry no tenant: install it for the scope check, the RLS session and the grading cache key.
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, principal.userId(), "lms"))) {
            if (!new AuthorizationCapabilityPolicy().isPlatformWide(principal)) {
                policy.readableAssignment(tenantId, assignmentId, new UserAccessContext(principal.userId(), tenantId,
                        null, null, null, null, AccessScopeAssembler.from(principal)));
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            Set<String> running = new HashSet<>();
            for (Attempt attempt : attempts.findInProgressByAssignment(tenantId, assignmentId)) {
                rows.add(row(attempt));
                running.add(attempt.getStudentId());
            }
            // Handed-in work completes the per-question grid; graded once here, never pushed again (it no longer changes).
            for (Attempt attempt : attempts.findLatestHandedInByAssignment(tenantId, assignmentId,
                    LmsStatePolicy.completedAttemptStates())) {
                if (!running.contains(attempt.getStudentId())) rows.add(row(attempt));
            }
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("topic", topic(assignmentId));
            frame.put("type", SNAPSHOT);
            frame.put("data", Map.of("rows", rows));
            sink.send(mapper.writeValueAsString(frame));
        } catch (ForbiddenException | ResourceNotFoundException denied) {
            // Not found and out of scope look the same to the caller.
            throw new RealtimeRejection("NOT_FOUND", "Assignment not found");
        }
        return RealtimeSubscription.NONE;
    }

    /**
     * After an attempt write (start, draft, submit, auto-close): pushes that student's row once the transaction
     * commits. Costs nothing when no teacher follows the assignment; a failure never fails the student's request.
     */
    public void attemptChanged(Attempt attempt) {
        if (attempt == null || attempt.getAssignmentId() == null) return;
        String topic = topic(attempt.getAssignmentId());
        if (hub.subscriberCount(topic) == 0) return;
        try {
            hub.publishAfterCommit(topic, ROW, row(attempt));
        } catch (RuntimeException failure) {
            log.debug("Live progress row for attempt {} skipped: {}", attempt.getId(), failure.toString());
        }
    }

    /** The student's player opened {@code attempt:<id>} on a running attempt. */
    RealtimeSubscription studentJoined(Attempt attempt, JsonNode data) {
        String attemptId = attempt.getId();
        presence.compute(attemptId, (id, current) -> {
            Presence next = current == null ? new Presence(attempt.getAssignmentId(), attempt.getStudentId()) : current;
            next.sockets++;
            next.apply(data, clock.millis());
            return next;
        });
        publishPresence(attemptId);
        return new RealtimeSubscription() {
            @Override
            public void onMessage(String type, JsonNode message) {
                if (!"presence".equals(type)) return;
                boolean[] changed = {false};
                presence.computeIfPresent(attemptId, (id, current) -> {
                    changed[0] = current.apply(message, clock.millis());
                    return current;
                });
                if (changed[0]) publishPresence(attemptId);
            }

            @Override
            public void onClose() {
                Presence left = presence.computeIfPresent(attemptId, (id, current) -> --current.sockets <= 0 ? null : current);
                if (left == null) publish(attempt.getAssignmentId(), presenceRow(attempt.getStudentId(), attemptId, null));
            }
        };
    }

    private void publishPresence(String attemptId) {
        Presence current = presence.get(attemptId);
        if (current != null) publish(current.assignmentId, presenceRow(current.studentId, attemptId, current));
    }

    private void publish(String assignmentId, Map<String, Object> row) {
        if (assignmentId != null) hub.publish(topic(assignmentId), ROW, row);
    }

    private Map<String, Object> row(Attempt attempt) {
        Map<String, Object> answers = new LinkedHashMap<>();
        Map<String, AttemptAnswer> stored = attempt.getAnswers() == null ? Map.of() : attempt.getAnswers();
        stored.forEach((id, answer) -> {
            if (answer != null && answer.getAnswer() != null) answers.put(id, answer.getAnswer());
        });
        Map<String, Object> row = presenceRow(attempt.getStudentId(), attempt.getId(),
                "in_progress".equalsIgnoreCase(attempt.getStatus()) ? presence.get(attempt.getId()) : null);
        row.put("status", attempt.getStatus());
        row.put("answered", answers.size());
        row.put("total", attempt.getTotalQuestions());
        grading.liveTally(attempt.getQuizVersionId(), answers).ifPresent(tally -> {
            row.put("correct", tally.correct());
            row.put("wrong", tally.wrong());
            row.put("total", tally.total());
            row.put("marks", tally.marks());
        });
        OffsetDateTime last = attempt.getLastActiveAt() == null ? attempt.getUpdatedAt() : attempt.getLastActiveAt();
        Presence seen = presence.get(attempt.getId());
        if (seen != null && (last == null || seen.at > last.toInstant().toEpochMilli())) {
            row.put("lastActivityAt", java.time.Instant.ofEpochMilli(seen.at).toString());
        } else {
            row.put("lastActivityAt", last == null ? null : last.toString());
        }
        return row;
    }

    /** {@code connected=false} when nobody holds the exam open; index/hidden only while connected. */
    private static Map<String, Object> presenceRow(String studentId, String attemptId, Presence current) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("studentId", studentId);
        row.put("attemptId", attemptId);
        row.put("connected", current != null);
        row.put("hidden", current != null && current.hidden);
        row.put("index", current == null ? null : current.index);
        if (current != null) row.put("lastActivityAt", java.time.Instant.ofEpochMilli(current.at).toString());
        return row;
    }

    static String topic(String assignmentId) {
        return PREFIX + ":" + assignmentId;
    }

    /** Guarded by {@link ConcurrentHashMap#compute} on its attempt id. */
    private static final class Presence {
        final String assignmentId;
        final String studentId;
        int sockets;
        Integer index;
        boolean hidden;
        long at;

        Presence(String assignmentId, String studentId) {
            this.assignmentId = assignmentId;
            this.studentId = studentId;
        }

        /**
         * Keeps the latest state; true when the teacher should hear about it now. Within a second of the last push
         * only a hide/show is pushed, so a client cannot flood the teacher (the next push carries the latest index).
         */
        boolean apply(JsonNode data, long now) {
            if (data == null || !data.isObject()) return false;
            JsonNode rawIndex = data.path("index");
            if (rawIndex.isInt() && rawIndex.asInt() >= 0 && rawIndex.asInt() < MAX_INDEX) index = rawIndex.asInt();
            boolean nextHidden = data.path("hidden").asBoolean(false);
            boolean hiddenChanged = nextHidden != hidden;
            hidden = nextHidden;
            if (!hiddenChanged && at != 0 && now - at < PRESENCE_MIN_GAP_MS) return false;
            at = now;
            return true;
        }
    }
}
