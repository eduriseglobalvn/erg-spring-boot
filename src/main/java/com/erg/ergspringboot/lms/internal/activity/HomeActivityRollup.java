package com.erg.ergspringboot.lms.internal.activity;

import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import jakarta.annotation.PreDestroy;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps the home activity rollups (V250, V272) current. A hand-in or a final manual grade only puts the attempt id in a
 * queue once its transaction commits; every few seconds one writer adds the queued attempts to the rollups and pushes
 * what changed today to {@code activity:home}. So the exam hot path never waits on a shared rollup row (V174), and
 * the socket gets one frame per flush however many students hand in.
 *
 * <p>shortcut: ids still in the queue are lost if the JVM dies, and a deleted attempt is not subtracted; the nightly
 * rebuild of the last {@value #REBUILD_DAYS} days from lms_attempts puts both right. Count exactly at once (an outbox
 * row in the submit transaction) if the home page ever has to match the reports to the second.
 */
@Component
public class HomeActivityRollup {

    static final String JOB_NAME = "lms-home-activity-rebuild";
    static final int REBUILD_DAYS = 7;
    private static final int BATCH = 500;
    private static final Logger log = LoggerFactory.getLogger(HomeActivityRollup.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final HomeActivityRealtimeChannel channel;
    private final ClusterJobLock jobLock;
    private final boolean enabled;
    private final Queue<Change> queue = new ConcurrentLinkedQueue<>();

    /** One hand-in and what it adds, per tenant, school, class, Vietnam day, hour and assignment kind. */
    record Delta(String tenantId, String schoolId, String classId, LocalDate day, int hour, String kind,
                 int submissions, double scoreSum, int scoredCount, int activeStudents) { }

    private record Change(String attemptId, boolean graded) { }

    @Autowired
    public HomeActivityRollup(NamedParameterJdbcTemplate jdbc,
            @Qualifier("postgresTransactionManager") PlatformTransactionManager transactions,
            HomeActivityRealtimeChannel channel, ObjectProvider<ClusterJobLock> jobLock,
            // Off with the scheduler (tests): nothing would ever drain the queue.
            @Value("${erg.lms.home-activity.enabled:${erg.scheduling.enabled:true}}") boolean enabled) {
        this(jdbc, new TransactionTemplate(transactions), channel, jobLock.getIfAvailable(), enabled);
    }

    HomeActivityRollup(NamedParameterJdbcTemplate jdbc, TransactionTemplate transaction,
            HomeActivityRealtimeChannel channel, ClusterJobLock jobLock, boolean enabled) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.channel = channel;
        this.jobLock = jobLock;
        this.enabled = enabled;
    }

    /** The attempt was handed in (submit, offline import or auto-close). Call inside the writing transaction. */
    public void handedIn(Attempt attempt) {
        enqueue(attempt, false);
    }

    /** The last manual grade made the attempt's score final; its hand-in was counted before. */
    public void graded(Attempt attempt) {
        enqueue(attempt, true);
    }

    private void enqueue(Attempt attempt, boolean graded) {
        // Self-practice has no assignment and is not on the home charts.
        if (!enabled || attempt == null || attempt.getId() == null || attempt.getAssignmentId() == null) return;
        Change change = new Change(attempt.getId(), graded);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            queue.add(change);
            return;
        }
        // After commit: the flush reads the attempt back, so it must not run before the hand-in is visible.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                queue.add(change);
            }
        });
    }

    @Scheduled(fixedDelayString = "${erg.lms.home-activity.flush-ms:5000}")
    @PreDestroy
    public void flush() {
        while (!queue.isEmpty()) {
            Set<String> handedIn = new HashSet<>();
            Set<String> graded = new HashSet<>();
            for (Change change = queue.poll(); change != null; change = handedIn.size() + graded.size() < BATCH ? queue.poll() : null) {
                (change.graded() ? graded : handedIn).add(change.attemptId());
            }
            try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
                List<Delta> deltas = transaction.execute(status -> apply(handedIn, graded));
                if (deltas != null && !deltas.isEmpty() && channel != null) {
                    channel.push(deltas, LocalDate.now(HomeActivityReader.ZONE));
                }
            } catch (RuntimeException failure) {
                // Not put back: a poison id would fail every flush. The nightly rebuild recounts these hand-ins.
                log.warn("Home activity rollup skipped {} hand-ins: {}", handedIn.size() + graded.size(), failure.toString());
            }
        }
    }

    /** Adds the attempts to the three rollups; runs in one maintenance transaction. Returns what was added. */
    List<Delta> apply(Collection<String> handedIn, Collection<String> graded) {
        Set<String> ids = new HashSet<>(handedIn);
        ids.addAll(graded);
        if (ids.isEmpty()) return List.of();
        List<Fact> facts = jdbc.query("""
                select tenant_id, attempt_id, student_id, school_id, class_id, day, hour, kind, scored, percent
                from lms_activity_facts where attempt_id in (:ids)
                order by submitted_at
                """, new MapSqlParameterSource("ids", ids), (row, number) -> new Fact(
                        new Delta(row.getString("tenant_id"), row.getString("school_id"), row.getString("class_id"),
                                row.getObject("day", LocalDate.class), row.getInt("hour"), row.getString("kind"), 0, 0, 0, 0),
                        row.getString("attempt_id"), row.getString("student_id"),
                        row.getBoolean("scored") ? row.getDouble("percent") : null));
        Map<Delta, double[]> sums = new LinkedHashMap<>(); // {submissions, scoreSum, scoredCount, activeStudents}
        for (Fact fact : facts) {
            double[] sum = sums.computeIfAbsent(fact.key(), unused -> new double[4]);
            if (handedIn.contains(fact.attemptId())) {
                sum[0]++;
                // The first hand-in of the day makes the student active; a second one changes no row.
                sum[3] += jdbc.update("""
                        insert into lms_activity_student_days (tenant_id, day, student_id, class_id, school_id, first_hour)
                        values (:tenant, :day, :student, :class, :school, :hour)
                        on conflict (tenant_id, day, student_id) do nothing
                        """, keyParams(fact.key()).addValue("student", fact.studentId())
                                .addValue("hour", fact.key().hour()));
            }
            // A hand-in still awaiting review has no final score; graded() brings it back here once it has.
            if (fact.percent() != null) {
                sum[1] += fact.percent();
                sum[2]++;
            }
        }
        List<Delta> deltas = new ArrayList<>(sums.size());
        sums.forEach((key, sum) -> {
            Delta delta = new Delta(key.tenantId(), key.schoolId(), key.classId(), key.day(), key.hour(), key.kind(),
                    (int) sum[0], sum[1], (int) sum[2], (int) sum[3]);
            if (delta.submissions() == 0 && delta.scoredCount() == 0) return;
            MapSqlParameterSource params = keyParams(key).addValue("kind", delta.kind()).addValue("hour", delta.hour())
                    .addValue("submissions", delta.submissions()).addValue("scoreSum", delta.scoreSum())
                    .addValue("scored", delta.scoredCount());
            jdbc.update("""
                    insert into lms_activity_daily (tenant_id, day, class_id, kind, school_id, submissions, score_sum, scored_count)
                    values (:tenant, :day, :class, :kind, :school, :submissions, :scoreSum, :scored)
                    on conflict (tenant_id, day, class_id, kind) do update set
                        submissions = lms_activity_daily.submissions + excluded.submissions,
                        score_sum = lms_activity_daily.score_sum + excluded.score_sum,
                        scored_count = lms_activity_daily.scored_count + excluded.scored_count
                    """, params);
            if (delta.submissions() > 0) {
                jdbc.update("""
                        insert into lms_activity_hourly (tenant_id, day, class_id, hour, school_id, submissions)
                        values (:tenant, :day, :class, :hour, :school, :submissions)
                        on conflict (tenant_id, day, class_id, hour) do update set
                            submissions = lms_activity_hourly.submissions + excluded.submissions
                        """, params);
            }
            deltas.add(delta);
        });
        return deltas;
    }

    /** One counted hand-in; {@code key} is its rollup cell with zero amounts, {@code percent} null until the score is final. */
    private record Fact(Delta key, String attemptId, String studentId, Double percent) { }

    private static MapSqlParameterSource keyParams(Delta key) {
        return new MapSqlParameterSource("tenant", key.tenantId()).addValue("day", key.day())
                .addValue("class", key.classId()).addValue("school", key.schoolId());
    }

    /** 02:30 Vietnam time: recount the days before today, when no hand-in for them is still on its way. */
    @Scheduled(cron = "${erg.lms.home-activity.rebuild-cron:0 30 2 * * *}", zone = "Asia/Ho_Chi_Minh")
    public void rebuildNightly() {
        if (!enabled) return;
        if (jobLock == null) rebuild();
        else jobLock.runExclusively(JOB_NAME, this::rebuild);
    }

    void rebuild() {
        LocalDate today = LocalDate.now(HomeActivityReader.ZONE);
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            transaction.executeWithoutResult(status -> jdbc.query(
                    "select erg_rebuild_lms_activity(:from, :to)",
                    new MapSqlParameterSource("from", today.minusDays(REBUILD_DAYS)).addValue("to", today.minusDays(1)),
                    // The function RETURNS void: reading its result as a value throws.
                    row -> { }));
        }
        log.info("LMS_HOME_ACTIVITY_REBUILD days={}", REBUILD_DAYS);
    }
}
