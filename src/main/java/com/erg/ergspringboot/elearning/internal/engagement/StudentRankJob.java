package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.lms.LmsAttemptGraded;
import com.erg.ergspringboot.lms.LmsAttemptSubmitted;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.Instant;
import java.time.OffsetDateTime;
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
 * Keeps student_rank current: a hand-in (or the manual grade that makes it final) appends its student's new facts at once; every
 * 15 minutes the sweep, per tenant, appends the deadlines that became MISSED (and hand-ins the hooks did not see, e.g.
 * auto-closed attempts) and the season roll-overs. The first sweep after deploy replays the current season of each tenant (marker
 * {@link #REPLAY} in student_rank_replay); the ledger is append-only, so deleting the marker only fills gaps.
 */
@Component
public class StudentRankJob {

    static final String JOB_NAME = "student-rank-lp";
    /**
     * Owner 17/12/2026: the replay no longer folds the season again (the old reconcile step): under the V2 bars that fold moved
     * students down a tier with a "RULES" change; V240 undid those. A replay now only appends facts not written yet.
     * xp-v8: owner 15/12/2026, a redo that beats the best earns 90% of the whole hand-in again (the gap rule dropped); one RULES
     * change per student, like xp-v7.
     * xp-v7: the redo gap rule only for redos after it went live, and one RULES change per student for what the rule change moved
     * (StudentRankService.reconcile). A rule change bumps this marker; it never deletes ledger rows again, so every change is logged.
     * xp-v6: V236 emptied the ledger for the 14/12/2026 rules (a redo earns only the gap to a perfect first try, self-study counts
     * again each Vietnam day) and reset the unhatched eggs to the unit rules; the replay rebuilds both. (xp-v5: V227.)
     * Do not bump it for a rule change any more: V239 scaled the bars, and a full fold would put the XP earned before
     * RankEngine.V2_START into the new, larger divisions and drop students.
     */
    static final String REPLAY = "xp-v8";
    /**
     * wallet-v3: owner 22/12/2026, coins lost to the old rushed rule topped up.
     * wallet-v2: owner 15/12/2026, retries written under the per-answer rule topped up to 90% of a first hand-in.
     * wallet-v1: owner 13/12/2026, coins backfilled from 1/9 for every student, not only those who open the shop. */
    static final String WALLET_REPLAY = "wallet-v3";
    /** redo-backfill-v1: owner 18/12/2026, redos from 1/12 the old rule paid 0 made up once (StudentRankService.backfillRedos). */
    static final String REDO_BACKFILL = "redo-backfill-v1";
    /** rushed-refund-v1: owner 22/12/2026 (#304), penalties the v4 rule would not give are paid back once, after V4_START. */
    static final String RUSHED_REFUND = "rushed-refund-v1";
    /** shortcut: the sweep only looks back this far for unrecorded facts; older ones wait for a replay (delete the marker). */
    static final int SWEEP_DAYS = 7;
    /** In school hours the sweep looks at the last day only (erg-system#655); all of {@link #SWEEP_DAYS} after a start and each night. */
    static final int DAY_SWEEP_DAYS = 1;
    private static final long SLOW_SWEEP_MS = 1_000;
    private static final Logger log = LoggerFactory.getLogger(StudentRankJob.class);

    private final StudentRankService ranks;
    private final StudentWalletService wallets;
    private final RankSeasons seasons;
    private final ClusterJobLock jobLock;
    private final boolean enabled;
    private volatile Instant lastFullSweep = Instant.EPOCH;

    public StudentRankJob(StudentRankService ranks, StudentWalletService wallets, RankSeasons seasons,
            ObjectProvider<ClusterJobLock> jobLock, @Value("${erg.elearning.rank.enabled:true}") boolean enabled) {
        this.ranks = ranks;
        this.seasons = seasons;
        this.wallets = wallets;
        this.jobLock = jobLock.getIfAvailable();
        this.enabled = enabled;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(LmsAttemptSubmitted event) {
        onFact(event.tenantId(), event.studentId(), event.occurredAt());
    }

    /** A hand-in that waited for a manual grade counts once the grade is final. */
    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(LmsAttemptGraded event) {
        onFact(event.tenantId(), event.studentId(), event.submittedAt());
    }

    private void onFact(String tenantId, String studentId, OffsetDateTime at) {
        if (!enabled) return;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            ranks.recompute(tenantId, studentId, at == null ? Instant.now() : at.toInstant());
            wallets.sync(tenantId, studentId);
        }
    }

    @Scheduled(initialDelayString = "${erg.elearning.rank.initial-delay-ms:60000}",
            fixedDelayString = "${erg.elearning.rank.fixed-delay-ms:900000}")
    public void sweep() {
        if (!enabled) return;
        if (jobLock == null) runOnce();
        else jobLock.runExclusively(JOB_NAME, this::runOnce);
    }

    /** Replays the tenants without the marker, then appends the pending students of each tenant. Returns the students done. */
    int runOnce() {
        Instant now = Instant.now();
        List<String> unreplayed;
        List<String> walletless;
        List<String> redoOwed;
        List<String> rushedOwed;
        List<String> tenants;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            unreplayed = ranks.tenantsWithoutReplay(REPLAY);
            walletless = ranks.tenantsWithoutReplay(WALLET_REPLAY);
            redoOwed = ranks.tenantsWithoutReplay(REDO_BACKFILL);
            // Only once the old rule has ended, so its last day is covered too.
            rushedOwed = now.isBefore(RankEngine.V4_START) ? List.of() : ranks.tenantsWithoutReplay(RUSHED_REFUND);
            tenants = ranks.tenants();
        }
        int days = sweepDays(now, lastFullSweep);
        if (days == SWEEP_DAYS) lastFullSweep = now;
        int done = 0;
        for (String tenantId : unreplayed) done += replay(tenantId, seasonOf(tenantId, now), now);
        for (String tenantId : walletless) replayWallets(tenantId, Season.at(now));
        for (String tenantId : tenants) {
            List<String> pending;
            Season season = seasonOf(tenantId, now);
            try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
                pending = ranks.pending(tenantId, season, now, days);
            }
            for (String studentId : pending) {
                if (recompute(tenantId, studentId, now)) done++;
            }
        }
        // After the pending appends, so the make-up row starts from an up-to-date rank.
        for (String tenantId : redoOwed) makeUp(tenantId, REDO_BACKFILL, seasonOf(tenantId, now), now, ranks::backfillRedos);
        for (String tenantId : rushedOwed) makeUp(tenantId, RUSHED_REFUND, seasonOf(tenantId, now), now, ranks::refundRushed);
        long ms = java.time.Duration.between(now, Instant.now()).toMillis();
        // A slow sweep is logged even when it found nothing to append: it is what a regression of the query looks like.
        if (done > 0 || ms >= SLOW_SWEEP_MS) {
            log.info("STUDENT_RANK_SWEEP replayedTenants={} students={} days={} ms={}", unreplayed.size(), done, days, ms);
        }
        return done;
    }

    /** The whole window on the first run, then once a night (22:00 to 05:59 Vietnam time); the last day otherwise. */
    static int sweepDays(Instant now, Instant lastFull) {
        if (lastFull.equals(Instant.EPOCH)) return SWEEP_DAYS;
        int hour = now.atZone(LeaderboardXp.ZONE).getHour();
        boolean night = hour >= 22 || hour < 6;
        return night && lastFull.isBefore(now.minus(java.time.Duration.ofHours(10))) ? SWEEP_DAYS : DAY_SWEEP_DAYS;
    }

    /** The tenant's season now: the admin's resets cut the school year (BUG-100). */
    private Season seasonOf(String tenantId, Instant now) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            return seasons.at(tenantId, now);
        }
    }

    /**
     * Appends every student of the tenant with a fact this season. The marker is set even when a few fail
     * (they are logged; the sweep retries them on their next activity), so the full pass runs once.
     */
    int replay(String tenantId, Season season, Instant now) {
        int done = 0;
        int failed = 0;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            List<String> students = ranks.studentsOf(tenantId, season);
            for (String studentId : students) {
                if (recompute(tenantId, studentId, now)) done++;
                else failed++;
            }
            ranks.markReplayed(tenantId, REPLAY, season, done);
        }
        log.info("Rank replay for tenant {} season {}: {} student(s), {} failed", tenantId, season.key(), done, failed);
        return done;
    }

    /** Brings every student wallet of the tenant up to date once; the ledger ids are deterministic, so a rerun only fills gaps. */
    int replayWallets(String tenantId, Season season) {
        int done = 0;
        int failed = 0;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            for (String studentId : wallets.studentsOf(tenantId)) {
                try {
                    wallets.sync(tenantId, studentId);
                    done++;
                } catch (RuntimeException error) {
                    failed++;
                    log.warn("Wallet sync failed for student {} of tenant {}: {}", studentId, tenantId, error.getMessage());
                }
            }
            ranks.markReplayed(tenantId, WALLET_REPLAY, season, done);
        }
        log.info("Wallet replay for tenant {}: {} student(s), {} failed", tenantId, done, failed);
        return done;
    }

    interface MakeUp {
        int pay(String tenantId, String studentId, Season season);
    }

    /** Pays each student of the tenant the make-up {@code name} once; its row ids are fixed, so a rerun after a failure adds nothing twice. */
    int makeUp(String tenantId, String name, Season season, Instant now, MakeUp makeUp) {
        int students = 0;
        int xp = 0;
        int failed = 0;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            for (String studentId : ranks.studentsOf(tenantId, season)) {
                try {
                    ranks.recompute(tenantId, studentId, now);
                    int added = makeUp.pay(tenantId, studentId, season);
                    if (added > 0) students++;
                    xp += added;
                } catch (RuntimeException error) {
                    failed++;
                    log.warn("Rank make-up {} failed for student {} of tenant {}: {}", name, studentId, tenantId, error.getMessage());
                }
            }
            ranks.markReplayed(tenantId, name, season, students);
        }
        log.info("Rank make-up {} for tenant {}: {} student(s) got {} XP, {} failed", name, tenantId, students, xp, failed);
        return students;
    }

    private boolean recompute(String tenantId, String studentId, Instant now) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
            ranks.recompute(tenantId, studentId, now);
            wallets.sync(tenantId, studentId);
            return true;
        } catch (RuntimeException error) {
            // One broken student must not stop the others; the next sweep picks them up again.
            log.warn("Rank recompute failed for student {} of tenant {}: {}", studentId, tenantId, error.getMessage());
            return false;
        }
    }
}
