package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.DayOfWeek;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Stores the week's percentile tier of every student. Replaced by the LP rank (StudentRankJob): the cron is off unless
 * {@code erg.elearning.tier.cron} sets one; the manual runStudentTierUpdate still works. Safe to run twice (it replaces the week).
 */
@Component
public class StudentTierJob {

    static final String JOB_NAME = "student-tier-week";
    private static final Logger log = LoggerFactory.getLogger(StudentTierJob.class);

    private final StudentTierService tiers;
    private final ClusterJobLock jobLock;

    public StudentTierJob(StudentTierService tiers, ObjectProvider<ClusterJobLock> jobLock) {
        this.tiers = tiers;
        this.jobLock = jobLock.getIfAvailable();
    }

    @Scheduled(cron = "${erg.elearning.tier.cron:-}", zone = "Asia/Ho_Chi_Minh")
    public void weekly() {
        // One instance runs the update, like the other cluster jobs.
        if (jobLock == null) run(mondayOf(LocalDate.now(LeaderboardXp.ZONE)));
        else jobLock.runExclusively(JOB_NAME, () -> run(mondayOf(LocalDate.now(LeaderboardXp.ZONE))));
    }

    /** Also the backfill entry point: {@code weekStart} must be a Monday. */
    public void run(LocalDate weekStart) {
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) throw new IllegalArgumentException("weekStart must be a Monday");
        int failed = 0;
        // Reads every tenant and writes RLS-protected tables, so it runs in maintenance mode like the other sweep jobs.
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            for (StudentTierService.Cohort cohort : tiers.cohorts()) {
                try {
                    tiers.refreshCohort(cohort, weekStart);
                } catch (RuntimeException error) {
                    // One broken cohort must not stop the others; the next run replaces the week again.
                    failed++;
                    log.error("Tier update failed for school {} grade {} week {}", cohort.schoolId(), cohort.grade(), weekStart, error);
                }
            }
        }
        log.info("Tier update for week {} done, {} cohort(s) failed", weekStart, failed);
    }

    /**
     * Manual run for one tenant (admin mutation), in the caller's own tenant context, for the current week. Safe to repeat:
     * {@link StudentTierService#refreshCohort} replaces the week and derives its state from earlier weeks only. Runs under the
     * same cluster lock as the weekly job, so a double click (or a click during the cron run) returns 0 instead of a second pass.
     */
    public int runForTenant(String tenantId) {
        Integer students = jobLock == null ? tenantRun(tenantId) : jobLock.callExclusively(JOB_NAME, () -> tenantRun(tenantId));
        if (students == null) {
            log.info("Manual tier update for tenant {} skipped: another run holds the lock", tenantId);
            return 0;
        }
        return students;
    }

    private int tenantRun(String tenantId) {
        LocalDate weekStart = mondayOf(LocalDate.now(LeaderboardXp.ZONE));
        int students = 0;
        for (StudentTierService.Cohort cohort : tiers.cohorts()) {
            if (cohort.tenantId().equals(tenantId)) students += tiers.refreshCohort(cohort, weekStart);
        }
        log.info("Manual tier update for tenant {} week {}: {} student(s)", tenantId, weekStart, students);
        return students;
    }

    static LocalDate mondayOf(LocalDate day) {
        return day.with(DayOfWeek.MONDAY);
    }
}
