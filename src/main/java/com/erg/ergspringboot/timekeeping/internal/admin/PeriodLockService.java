package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.timekeeping.DayStatus;
import com.erg.ergspringboot.timekeeping.PeriodStage;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PeriodLockView;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.request.RequestService;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPeriodLock;
import com.erg.ergspringboot.timekeeping.persistence.TkPeriodLockRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locks / reopens a school's month. Locking needs the month to be over and no PENDING request touching it (409
 * "Còn n đơn chưa duyệt trong kỳ"); locking twice is a no-op. Before the lock row is written every day of the month
 * is closed for the school, so no provisional row (IN without OUT, no row for an absence) is frozen. Reopening
 * needs a reason and is audited; once reopened, punches, approvals and recomputes reach the month again (they all check the open lock row).
 */
@Service
public class PeriodLockService {

    private final TkPeriodLockRepository locks;
    private final TkRequestRepository requests;
    private final AdminSupport support;
    private final DayAggregationService days;
    private final TkDayRepository dayRows;
    private final WorkContextResolver context;

    PeriodLockService(TkPeriodLockRepository locks, TkRequestRepository requests, AdminSupport support,
            DayAggregationService days, TkDayRepository dayRows, WorkContextResolver context) {
        this.dayRows = dayRows;
        this.context = context;
        this.locks = locks;
        this.requests = requests;
        this.support = support;
        this.days = days;
    }

    @Transactional
    public PeriodLockView lock(String tenantId, String actorId, String schoolId, String period) {
        return lock(tenantId, SchoolScope.TENANT, actorId, schoolId, period);
    }

    @Transactional
    public PeriodLockView lock(String tenantId, SchoolScope scope, String actorId, String schoolId, String period) {
        return lock(tenantId, scope, actorId, schoolId, period, false);
    }

    /** @param force lock although {@link #requireExplained} would refuse; written in the audit row */
    @Transactional
    public PeriodLockView lock(String tenantId, SchoolScope scope, String actorId, String schoolId, String period,
            boolean force) {
        YearMonth month = AdminSupport.period(period);
        support.requireSchool(tenantId, scope, schoolId);
        TkPeriodLock row = locks.findByTenantIdAndSchoolIdAndPeriod(tenantId, schoolId, period).orElse(null);
        if (row != null && row.getReopenedAt() == null) return view(row);
        if (!support.today().isAfter(month.atEndOfMonth())) {
            throw AdminSupport.conflict("PERIOD_NOT_ENDED", "Kỳ công chưa kết thúc");
        }
        // a submit holds the same lock, so none can become PENDING between this count and the lock row
        requests.advisoryLock(RequestService.periodLockKey(tenantId, schoolId));
        long pending = requests.countPendingTouching(tenantId, schoolId, month.atDay(1), month.atEndOfMonth());
        if (pending > 0) {
            throw AdminSupport.conflict("PENDING_REQUESTS", "Còn " + pending + " đơn chưa duyệt trong kỳ");
        }
        days.closeMonth(tenantId, schoolId, month);
        if (!force) requireExplained(tenantId, schoolId, month);
        if (row == null) {
            row = new TkPeriodLock();
            row.setTenantId(tenantId);
            row.setSchoolId(schoolId);
            row.setPeriod(period);
        }
        Instant now = support.clock().instant();
        row.setLockedAt(now);
        row.setLockedBy(actorId);
        row.setReopenedAt(null);
        row.setReopenedBy(null);
        row = locks.save(row);
        support.audit(tenantId, actorId, "LOCK_PERIOD", "PERIOD", row.getId(),
                Map.of("schoolId", schoolId, "period", period, "force", force));
        return view(row);
    }

    /**
     * 409 while someone can still explain a missing punch of the month: locking would take away the days the policy gives
     * them. The refusal rolls back the close above; the lock succeeds once the window has passed, or with {@code force}.
     */
    private void requireExplained(String tenantId, String schoolId, YearMonth month) {
        LocalDate today = support.today();
        int people = 0;
        LocalDate last = null;
        Set<String> seen = new HashSet<>();
        for (TkDay day : dayRows.findByTenantIdAndSchoolIdInAndWorkDateBetween(tenantId, List.of(schoolId), month.atDay(1),
                month.atEndOfMonth())) {
            if (day.getStatus() != DayStatus.MISSING_PUNCH) continue;
            LocalDate until = day.getWorkDate().plusDays(
                    context.policyFor(tenantId, schoolId, day.getWorkDate()).getExplanationWindowDays());
            if (until.isBefore(today)) continue;
            if (seen.add(day.getUserId())) people++;
            if (last == null || until.isAfter(last)) last = until;
        }
        if (people > 0) {
            throw AdminSupport.conflict("EXPLANATION_WINDOW_OPEN", "Còn " + people + " người thiếu chấm công đang trong hạn giải trình,"
                    + " đến hết ngày " + last.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        }
    }

    @Transactional
    public PeriodLockView reopen(String tenantId, String actorId, String schoolId, String period, String reason) {
        return reopen(tenantId, SchoolScope.TENANT, actorId, schoolId, period, reason);
    }

    @Transactional
    public PeriodLockView reopen(String tenantId, SchoolScope scope, String actorId, String schoolId, String period,
            String reason) {
        AdminSupport.period(period);
        if (reason == null || reason.isBlank()) throw AdminSupport.bad("REASON_REQUIRED", "Nhập lý do mở lại kỳ");
        if (reason.length() > 1000) throw AdminSupport.bad("REASON_TOO_LONG", "Lý do tối đa 1000 ký tự");
        support.requireSchool(tenantId, scope, schoolId);
        TkPeriodLock row = locks.findByTenantIdAndSchoolIdAndPeriod(tenantId, schoolId, period)
                .filter(lock -> lock.getReopenedAt() == null)
                .orElseThrow(() -> AdminSupport.conflict("PERIOD_NOT_LOCKED", "Kỳ công chưa chốt"));
        row.setReopenedAt(support.clock().instant());
        row.setReopenedBy(actorId);
        support.audit(tenantId, actorId, "REOPEN_PERIOD", "PERIOD", row.getId(),
                Map.of("schoolId", schoolId, "period", period, "reason", reason.strip()));
        return view(row);
    }

    private static PeriodLockView view(TkPeriodLock row) {
        return new PeriodLockView(row.getSchoolId(), row.getPeriod(),
                row.getReopenedAt() == null ? PeriodStage.LOCKED : PeriodStage.REVIEW, row.getLockedAt(),
                row.getLockedBy(), row.getReopenedAt(), row.getReopenedBy());
    }
}
