package com.erg.ergspringboot.lms.internal.activity;

import com.erg.ergspringboot.lms.internal.activity.HomeActivityRollup.Delta;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.AccessScopeAssembler;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Topic {@code activity:home}: today's point of the home page charts. Subscribe with {@code {"schoolId"?}}; the same
 * permission and class scope as {@code GET /api/v1/lms/home/activity}. The only frame is {@code delta}
 * {@code {date, hour, practice, test, activeStudents, scoreSum, scoredCount, schools: {<schoolId>: handIns}}}: what the
 * hand-ins of the last few seconds add to today (and to that hour) inside the subscriber's scope. The client adds it
 * to what it read over REST and reads again after a reconnect. {@link HomeActivityRollup} pushes at most once per flush.
 *
 * <p>shortcut: subscribers live in this JVM, like the hub's; with several backend instances the deltas need the same
 * shared pub/sub.
 */
@Component
public class HomeActivityRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "activity";
    static final String TOPIC = PREFIX + ":home";

    private final MethodAuthorizationEvaluator permissions;
    private final ObjectMapper mapper;
    private final Set<Follower> followers = ConcurrentHashMap.newKeySet();

    public HomeActivityRealtimeChannel(MethodAuthorizationEvaluator permissions, ObjectMapper mapper) {
        this.permissions = permissions;
        this.mapper = mapper;
    }

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink) {
        ErgPrincipal principal = caller.principal();
        if (!"home".equals(key)) throw new RealtimeRejection("UNKNOWN_TOPIC", "Unknown topic");
        if (principal == null || !permissions.isAllowedAny(caller.authentication(),
                "lms.assignment.progress.read", "lms.grade.read", "lms.manage", "*")) {
            throw new RealtimeRejection("FORBIDDEN", "Not allowed to follow the home activity");
        }
        String schoolId = data != null && data.path("schoolId").isString() ? data.path("schoolId").asString("") : null;
        Follower follower = new Follower(ActivityScope.of(new UserAccessContext(principal.userId(), principal.tenantId(),
                null, null, null, null, AccessScopeAssembler.from(principal)), schoolId), sink);
        followers.add(follower);
        return new RealtimeSubscription() {
            @Override
            public void onClose() {
                followers.remove(follower);
            }
        };
    }

    boolean hasFollowers() {
        return !followers.isEmpty();
    }

    /** Sends each follower the part of today's deltas inside its scope, one frame per hour touched. */
    void push(List<Delta> deltas, LocalDate today) {
        for (Follower follower : followers) {
            Map<Integer, Sum> byHour = new TreeMap<>();
            for (Delta delta : deltas) {
                if (!today.equals(delta.day()) || !follower.scope.covers(delta.tenantId(), delta.schoolId(), delta.classId())) continue;
                Sum sum = byHour.computeIfAbsent(delta.hour(), hour -> new Sum());
                if ("testing".equals(delta.kind())) sum.test += delta.submissions();
                else sum.practice += delta.submissions();
                sum.activeStudents += delta.activeStudents();
                sum.scoreSum += delta.scoreSum();
                sum.scoredCount += delta.scoredCount();
                if (delta.submissions() > 0) sum.schools.merge(delta.schoolId(), delta.submissions(), Integer::sum);
            }
            byHour.forEach((hour, sum) -> {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("date", today.toString());
                data.put("hour", hour);
                data.put("practice", sum.practice);
                data.put("test", sum.test);
                data.put("activeStudents", sum.activeStudents);
                data.put("scoreSum", sum.scoreSum);
                data.put("scoredCount", sum.scoredCount);
                data.put("schools", sum.schools);
                Map<String, Object> frame = new LinkedHashMap<>();
                frame.put("topic", TOPIC);
                frame.put("type", "delta");
                frame.put("data", data);
                follower.sink.send(mapper.writeValueAsString(frame));
            });
        }
    }

    private static final class Sum {
        int practice;
        int test;
        int activeStudents;
        int scoredCount;
        double scoreSum;
        final Map<String, Integer> schools = new TreeMap<>();
    }

    /** Identity equality on purpose: one socket subscription is one follower. */
    private static final class Follower {
        final ActivityScope scope;
        final RealtimeSink sink;

        Follower(ActivityScope scope, RealtimeSink sink) {
            this.scope = scope;
            this.sink = sink;
        }
    }
}
