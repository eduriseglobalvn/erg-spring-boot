package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.StudentRankService.StudentRef;
import com.erg.ergspringboot.lms.LmsAttemptSubmitted;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;

/**
 * Keeps student_rank current: a hand-in recomputes its student at once; every 15 minutes the sweep writes the deadlines that
 * became MISSED (and hand-ins the hook did not see, e.g. auto-closed attempts) and the season roll-overs. The first sweep after
 * deploy replays the current season of each tenant (marker {@link #REPLAY} in student_rank_replay; delete it to replay again).
 */
@Component
public class StudentRankJob {

    static final String JOB_NAME = "student-rank-lp";
    static final String REPLAY = "lp-v1";
    /** shortcut: the sweep only looks back this far for unrecorded facts; older ones wait for a replay (delete the marker). */
    static final int SWEEP_DAYS = 7;
    private static final Logger log = LoggerFactory.getLogger(StudentRankJob.class);

    private final StudentRankService ranks;
    private final ClusterJobLock jobLock;
    private final boolean enabled;

    public StudentRankJob(StudentRankService ranks, ObjectProvider<ClusterJobLock> jobLock,
            @Value("${erg.elearning.rank.enabled:true}") boolean enabled) {
        this.ranks = ranks;
        this.jobLock = jobLock.getIfAvailable();
        this.enabled = enabled;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(LmsAttemptSubmitted event) {
        if (!enabled) return;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(event.tenantId(), null, "system"))) {
            Instant at = event.occurredAt() == null ? Instant.now() : event.occurredAt().toInstant();
            ranks.recompute(event.tenantId(), event.studentId(), at);
            // A late event from the previous season also moves the start of the current one.
            if (!Season.at(at).equals(Season.at(Instant.now()))) ranks.recompute(event.tenantId(), event.studentId(), Instant.now());
        }
    }

    @Scheduled(initialDelayString = "${erg.elearning.rank.initial-delay-ms:60000}",
            fixedDelayString = "${erg.elearning.rank.fixed-delay-ms:900000}")
    public void sweep() {
        if (!enabled) return;
        if (jobLock == null) runOnce();
        else jobLock.runExclusively(JOB_NAME, this::runOnce);
    }

    /** Replays the tenants without the marker, then writes the pending students. Returns the students recomputed. */
    int runOnce() {
        Instant now = Instant.now();
        Season season = Season.at(now);
        List<String> tenants;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            tenants = ranks.tenantsWithoutReplay(REPLAY);
        }
        int done = 0;
        for (String tenantId : tenants) done += replay(tenantId, season, now);
        List<StudentRef> pending;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            pending = ranks.pending(season, now, SWEEP_DAYS);
        }
        for (StudentRef ref : pending) {
            if (recompute(ref.tenantId(), ref.studentId(), now)) done++;
        }
        if (done > 0) log.info("STUDENT_RANK_SWEEP season={} replayedTenants={} students={}", season.key(), tenants.size(), done);
        return done;
    }

    /** Recomputes every student of the tenant with a fact this season; idempotent, so a crash halfway is fixed by the next run. */
    int replay(String tenantId, Season season, Instant now) {
        int done = 0;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            List<String> students = ranks.studentsOf(tenantId, season);
            for (String studentId : students) {
                if (recompute(tenantId, studentId, now)) done++;
            }
            ranks.markReplayed(tenantId, REPLAY, season, done);
        }
        log.info("Rank replay for tenant {} season {}: {} student(s)", tenantId, season.key(), done);
        return done;
    }

    private boolean recompute(String tenantId, String studentId, Instant now) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            ranks.recompute(tenantId, studentId, now);
            return true;
        } catch (RuntimeException error) {
            // One broken student must not stop the others; the next sweep picks them up again.
            log.warn("Rank recompute failed for student {} of tenant {}: {}", studentId, tenantId, error.getMessage());
            return false;
        }
    }
}
