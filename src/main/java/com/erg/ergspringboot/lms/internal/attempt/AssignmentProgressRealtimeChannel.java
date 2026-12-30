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
import java.time.Instant;
import java.time.OffsetDateTime;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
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
 * "left". The player subscribes with {@code {openId, index, question, hidden, device}} ({@code openId} fixed per page
 * load; {@code index} is the student's own, possibly shuffled, position; {@code question} the runtime question id, so the
 * teacher's grid can mark the package question) and sends {@code presence {index, question, hidden, leaving?}} on
 * question change, tab hide/show and pagehide. Idle is decided by the
 * client from {@code lastActivityAt}. Correct/wrong counts and the per-question {@code marks} go to this topic only,
 * never to the student's.
 *
 * <p>Answer writes are coalesced per attempt and graded off the request thread ({@value #TALLY_DELAY_MS} ms after the
 * last draft, at once on hand-in), so the exam hot path never pays for the teacher's tally.
 *
 * <p>Activity (opens, tab leaves, time per question, the log) is stored per attempt by {@link AttemptActivityStore} on each of those
 * changes, so it survives a restart; rows carry {@code opens}, {@code tabLeaves} and {@code leftAt}.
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
    private static final int MAX_OPEN_ID = 64;
    private static final long PRESENCE_MIN_GAP_MS = 1_000;
    private static final int MAX_QUESTION_ID = 128;
    static final long TALLY_DELAY_MS = 1_500;
    private static final Set<String> DEVICES = Set.of("phone", "tablet", "desktop");
    private static final Logger log = LoggerFactory.getLogger(AssignmentProgressRealtimeChannel.class);

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final QuizAttemptGradingService grading;
    private final MethodAuthorizationEvaluator permissions;
    private final RealtimeHub hub;
    private final ObjectMapper mapper;
    private final AttemptActivityStore activity;
    private final Clock clock;
    private final Map<String, Presence> presence = new ConcurrentHashMap<>();
    /** Latest attempt write per attempt id still waiting for its tally. */
    private final Map<String, Attempt> pendingTally = new ConcurrentHashMap<>();
    /** Hand-in counters waiting for the hand-in's activity write, by attempt id. */
    private final Map<String, Map<String, Integer>> pendingIntegrity = new ConcurrentHashMap<>();
    private final Deferrer deferrer;
    private final TransactionTemplate reads;

    /** Runs a task later off the caller's thread; tests run it at once. */
    interface Deferrer {
        void later(Runnable task, long delayMs);
    }

    // @Lazy: the hub collects every channel, this channel publishes through the hub.
    @Autowired // two constructors: Spring needs to be told which one
    public AssignmentProgressRealtimeChannel(AttemptRepository attempts, LmsAssignmentAccessPolicy policy,
                                             QuizAttemptGradingService grading, MethodAuthorizationEvaluator permissions,
                                             @Lazy RealtimeHub hub, ObjectMapper mapper, AttemptActivityStore activity,
                                             @Qualifier("postgresTransactionManager") PlatformTransactionManager transactions) {
        this(attempts, policy, grading, permissions, hub, mapper, activity, Clock.systemUTC(), scheduler(),
                readOnly(transactions));
    }

    AssignmentProgressRealtimeChannel(AttemptRepository attempts, LmsAssignmentAccessPolicy policy,
                                      QuizAttemptGradingService grading, MethodAuthorizationEvaluator permissions,
                                      RealtimeHub hub, ObjectMapper mapper, AttemptActivityStore activity, Clock clock) {
        this(attempts, policy, grading, permissions, hub, mapper, activity, clock, (task, delayMs) -> task.run(), null);
    }

    AssignmentProgressRealtimeChannel(AttemptRepository attempts, LmsAssignmentAccessPolicy policy,
                                      QuizAttemptGradingService grading, MethodAuthorizationEvaluator permissions,
                                      RealtimeHub hub, ObjectMapper mapper, AttemptActivityStore activity, Clock clock,
                                      Deferrer deferrer, TransactionTemplate reads) {
        this.deferrer = deferrer;
        this.reads = reads;
        this.attempts = attempts;
        this.policy = policy;
        this.grading = grading;
        this.permissions = permissions;
        this.hub = hub;
        this.mapper = mapper;
        this.activity = activity;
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
            Map<String, AttemptActivity> activities = activitiesOf(tenantId, assignmentId);
            List<Map<String, Object>> rows = new ArrayList<>();
            Set<String> running = new HashSet<>();
            for (Attempt attempt : attempts.findInProgressByAssignment(tenantId, assignmentId)) {
                rows.add(withActivity(row(attempt), activities.get(attempt.getId())));
                running.add(attempt.getStudentId());
            }
            // Handed-in work completes the per-question grid; graded once here, never pushed again (it no longer changes).
            for (Attempt attempt : attempts.findLatestHandedInByAssignment(tenantId, assignmentId,
                    LmsStatePolicy.completedAttemptStates())) {
                if (!running.contains(attempt.getStudentId())) {
                    rows.add(withActivity(row(attempt), activities.get(attempt.getId())));
                }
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

    private static final List<String> INTEGRITY_KEYS = List.of(
            "focusLostCount", "pasteBlockedCount", "untrustedClickCount", "fastAnswerCount", "uniformClickCount");
    private static final int MAX_INTEGRITY_COUNT = 10_000;
    static final String OTHER_DEVICE_COUNT = "otherDeviceCount";

    /**
     * Keeps the hand-in's anti-cheat counters (the player's {@code integrity_summary} client event) on the attempt's
     * activity, so the teacher's progress view can flag them. Call before {@link #attemptChanged}. Never throws.
     *
     * <p>Inside the hand-in's transaction nothing is written: the activity store opens its own transaction, which
     * would hold a second pooled connection per hand-in and jam the pool when a class hands in together. The
     * counters wait for the commit and go into the same activity write as the hand-in ({@link #flushTally}).
     */
    public void integrityReported(Attempt attempt, List<Map<String, Object>> clientEvents) {
        Map<String, Integer> counters = integritySummary(clientEvents);
        if (counters == null || activity == null || attempt == null || attempt.getId() == null) return;
        if (attempt.getAssignmentId() != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            afterCommit(() -> pendingIntegrity.put(attempt.getId(), counters));
            return;
        }
        activity.record(attempt, a -> a.integrity = merged(a.integrity, counters));
    }

    /** The attempt was opened on a second signed-in device, which reads as someone doing it for the student. */
    public void otherDeviceOpened(Attempt attempt) {
        if (activity == null) return;
        publishPresence(attempt.getId(), activity.record(attempt, a -> {
            Map<String, Integer> counters = merged(a.integrity, Map.of());
            counters.merge(OTHER_DEVICE_COUNT, 1, (left, right) -> Math.min(MAX_INTEGRITY_COUNT, left + right));
            a.integrity = counters;
        }).orElse(null));
    }

    // The player's counters replace their own keys; the server-kept otherDeviceCount stays.
    private static Map<String, Integer> merged(Map<String, Integer> saved, Map<String, Integer> reported) {
        Map<String, Integer> counters = saved == null ? new LinkedHashMap<>() : new LinkedHashMap<>(saved);
        counters.putAll(reported);
        return counters;
    }

    /** The last {@code integrity_summary} event's known counters, clamped to 0..10000; null when there is none. */
    static Map<String, Integer> integritySummary(List<Map<String, Object>> events) {
        if (events == null) return null;
        for (int i = events.size() - 1; i >= 0; i--) {
            Map<String, Object> event = events.get(i);
            if (event == null || !"integrity_summary".equals(event.get("type"))
                    || !(event.get("result") instanceof Map<?, ?> result)) continue;
            Map<String, Integer> counters = new LinkedHashMap<>();
            for (String key : INTEGRITY_KEYS) {
                if (result.get(key) instanceof Number n) {
                    counters.put(key, (int) Math.max(0, Math.min(MAX_INTEGRITY_COUNT, n.longValue())));
                }
            }
            return counters.isEmpty() ? null : counters;
        }
        return null;
    }

    /**
     * After an attempt write (start, draft, submit, auto-close): once the transaction commits, logs the questions
     * whose mark changed (and the hand-in) to the attempt's activity, then pushes that student's row if a teacher
     * follows the assignment. A failure never fails the student's request.
     */
    public void attemptChanged(Attempt attempt) {
        if (attempt == null || attempt.getAssignmentId() == null) return;
        boolean started = !LmsStatePolicy.completedAttemptStates().contains(attempt.getStatus())
                && (attempt.getAnswers() == null || attempt.getAnswers().values().stream().noneMatch(a -> a != null && a.getAnswer() != null));
        // Start with nobody watching: nothing to log or publish.
        if (started && hub.subscriberCount(topic(attempt.getAssignmentId())) == 0) return;
        boolean handedIn = LmsStatePolicy.completedAttemptStates().contains(attempt.getStatus());
        afterCommit(() -> {
            // Only the first write of a burst schedules a flush; later ones just replace the attempt it will grade.
            if (pendingTally.put(attempt.getId(), attempt) == null || handedIn) {
                deferrer.later(() -> flushTally(attempt.getId()), handedIn ? 0 : TALLY_DELAY_MS);
            }
        });
    }

    /**
     * Grades the latest write of one attempt, logs the questions whose mark changed (and the hand-in) to its activity,
     * then pushes that student's row if a teacher follows the assignment. Never throws.
     */
    void flushTally(String attemptId) {
        Attempt attempt = pendingTally.remove(attemptId);
        if (attempt == null) return;
        try (TenantContext.Scope ignored = TenantContext.scope(
                TenantContext.of(attempt.getTenantId(), attempt.getStudentId(), "lms"))) {
            // A scheduler thread has no transaction: the published-version read needs one for the tenant GUC.
            Map<String, Object> row = reads == null ? row(attempt) : reads.execute(status -> row(attempt));
            String marks = row.get("marks") instanceof String text ? text : null;
            boolean handedIn = LmsStatePolicy.completedAttemptStates().contains(attempt.getStatus());
            boolean nothingToLog = !handedIn && (marks == null || marks.chars().allMatch(mark -> mark == '-'));
            Map<String, Integer> integrity = handedIn ? pendingIntegrity.remove(attemptId) : null;
            AttemptActivity saved = nothingToLog ? null : activity.record(attempt, a -> {
                if (integrity != null) a.integrity = merged(a.integrity, integrity);
                a.answered(marks, now());
                if (handedIn) a.handedIn(now());
            }).orElse(null);
            String topic = topic(attempt.getAssignmentId());
            if (hub.subscriberCount(topic) > 0) hub.publish(topic, ROW, withActivity(row, saved));
        } catch (RuntimeException failure) {
            log.debug("Live progress row for attempt {} skipped: {}", attemptId, failure.toString());
        }
    }

    private static Deferrer scheduler() {
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "live-progress-tally");
            thread.setDaemon(true);
            return thread;
        });
        return (task, delayMs) -> executor.schedule(() -> {
            try {
                task.run();
            } catch (RuntimeException failure) {
                log.debug("Live progress tally failed: {}", failure.toString());
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    private static TransactionTemplate readOnly(PlatformTransactionManager transactions) {
        if (transactions == null) return null;
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setReadOnly(true);
        return template;
    }

    /** The student's player opened {@code attempt:<id>} on a running attempt. */
    RealtimeSubscription studentJoined(Attempt attempt, JsonNode data) {
        String attemptId = attempt.getId();
        Presence joined = presence.compute(attemptId, (id, current) -> {
            Presence next = current == null ? new Presence(attempt.getAssignmentId(), attempt.getStudentId()) : current;
            next.sockets++;
            next.leaving = false;
            next.apply(data, clock.millis());
            return next;
        });
        String openId = openId(data);
        boolean hidden = joined.hidden;
        String question = joined.question;
        String device = device(data);
        publishPresence(attemptId, activity.record(attempt, a -> {
            a.opened(openId, hidden, device, now());
            a.focused(question, hidden, now());
        }).orElse(null));
        return new RealtimeSubscription() {
            @Override
            public void onMessage(String type, JsonNode message) {
                if (!"presence".equals(type)) return;
                boolean[] changed = {false, false, false};
                Presence current = presence.computeIfPresent(attemptId, (id, held) -> {
                    boolean wasHidden = held.hidden;
                    String wasQuestion = held.question;
                    changed[0] = held.apply(message, clock.millis());
                    changed[1] = wasHidden != held.hidden;
                    changed[2] = held.question != null && !held.question.equals(wasQuestion);
                    if (message != null && message.path("leaving").asBoolean(false)) held.leaving = true;
                    return held;
                });
                if (current == null) return;
                AttemptActivity saved = null;
                if (current.leaving) {
                    // pagehide: the page is going away, so a hide just before it is a close, not a tab leave.
                    saved = activity.record(attempt, a -> a.closed(true, now())).orElse(null);
                } else if (changed[1] || changed[2]) {
                    boolean hiddenNow = current.hidden;
                    String questionNow = current.question;
                    boolean visibility = changed[1];
                    saved = activity.record(attempt, a -> {
                        if (visibility) a.visibility(hiddenNow, now());
                        a.focused(questionNow, hiddenNow, now());
                    }).orElse(null);
                }
                if (changed[0] || saved != null) publishPresence(attemptId, saved);
            }

            @Override
            public void onClose() {
                Presence[] last = {null};
                Presence left = presence.computeIfPresent(attemptId, (id, held) -> {
                    if (--held.sockets > 0) return held;
                    last[0] = held;
                    return null;
                });
                if (left != null) return;
                // A page that said goodbye (pagehide) is already logged as closed; a dropped socket is logged here.
                AttemptActivity saved = last[0] != null && last[0].leaving ? null
                        : activity.record(attempt, a -> a.closed(false, now())).orElse(null);
                publish(attempt.getAssignmentId(), withActivity(presenceRow(attempt.getStudentId(), attemptId, null), saved));
            }
        };
    }

    private Map<String, AttemptActivity> activitiesOf(String tenantId, String assignmentId) {
        try {
            return activity.byAssignment(tenantId, assignmentId);
        } catch (RuntimeException failure) {
            log.warn("Attempt activity of assignment {} not loaded: {}", assignmentId, failure.toString());
            return Map.of();
        }
    }

    private void publishPresence(String attemptId, AttemptActivity saved) {
        Presence current = presence.get(attemptId);
        if (current != null) {
            publish(current.assignmentId, withActivity(presenceRow(current.studentId, attemptId, current), saved));
        }
    }

    private void publish(String assignmentId, Map<String, Object> row) {
        if (assignmentId != null) hub.publish(topic(assignmentId), ROW, row);
    }

    private Instant now() {
        return Instant.ofEpochMilli(clock.millis());
    }

    /** Phone, tablet or desktop from the player's hint; anything else is not stored. */
    private static String device(JsonNode data) {
        if (data == null || !data.path("device").isString()) return null;
        String value = data.path("device").asString("");
        return DEVICES.contains(value) ? value : null;
    }

    private static String openId(JsonNode data) {
        if (data == null || !data.path("openId").isString()) return null;
        String value = data.path("openId").asString("").trim();
        return value.isEmpty() || value.length() > MAX_OPEN_ID ? null : value;
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    action.run();
                } catch (RuntimeException failure) {
                    log.debug("Live progress after commit failed: {}", failure.toString());
                }
            }
        });
    }

    /** Opens, completed tab leaves and the start of the leave going on now; untouched when nothing is stored. */
    private static Map<String, Object> withActivity(Map<String, Object> row, AttemptActivity saved) {
        if (saved == null) return row;
        row.put("opens", saved.opens);
        row.put("tabLeaves", saved.tabLeaves);
        row.put("leftAt", saved.hiddenSince == null ? null : saved.hiddenSince.toString());
        row.put("integrity", saved.integrity);
        return row;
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
        row.put("question", current == null ? null : current.question);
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
        String question;
        boolean hidden;
        boolean leaving;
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
            String rawQuestion = data.path("question").isString() ? data.path("question").asString("").trim() : "";
            if (!rawQuestion.isEmpty() && rawQuestion.length() <= MAX_QUESTION_ID) question = rawQuestion;
            boolean nextHidden = data.path("hidden").asBoolean(false);
            boolean hiddenChanged = nextHidden != hidden;
            hidden = nextHidden;
            if (!hiddenChanged && at != 0 && now - at < PRESENCE_MIN_GAP_MS) return false;
            at = now;
            return true;
        }
    }
}
