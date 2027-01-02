package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.calendar.TeacherPeriod;
import com.erg.ergspringboot.utils.IdGenerator;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.ReviewDecision;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayChange;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayCorrectionCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayPunch;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayRecord;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchAttempt;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.day.ApprovedTiming;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchCodeGenerator;
import com.erg.ergspringboot.timekeeping.internal.request.RequestNotifier;
import com.erg.ergspringboot.timekeeping.internal.request.RequestViewAssembler;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLog;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLogRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchAttemptRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * "Sửa công": Phòng đào tạo sets the real IN / OUT time of one person's day. The time becomes a punch of method ADMIN and
 * the punches it replaces are kept as REJECTED with the reason, so the day is worked out by the ordinary rules, every
 * later recompute gives the same result, and nothing that was recorded is lost. Audited, and the teacher is told.
 */
@Service
public class DayCorrectionService {

    static final String METHOD = "ADMIN";
    static final String ACTION = "CORRECT_DAY";
    private static final String TARGET = "DAY";
    private static final int REASON_MAX = 500;

    private final TkPunchRepository punches;
    private final TkPunchAttemptRepository attempts;
    private final TkDayRepository days;
    private final TkRequestRepository requests;
    private final TkAuditLogRepository audits;
    private final RequestViewAssembler requestViews;
    private final DayAggregationService aggregation;
    private final PunchCodeGenerator codes;
    private final WorkContextResolver context;
    private final TeacherPeriodReader calendar;
    private final RequestNotifier notifier;
    private final AdminSupport support;
    private final TransactionTemplate write;
    private final TransactionTemplate readOnly;

    DayCorrectionService(TkPunchRepository punches, TkPunchAttemptRepository attempts, TkDayRepository days,
            TkRequestRepository requests, TkAuditLogRepository audits, RequestViewAssembler requestViews,
            DayAggregationService aggregation, PunchCodeGenerator codes, WorkContextResolver context,
            TeacherPeriodReader calendar, RequestNotifier notifier, AdminSupport support,
            PlatformTransactionManager transactionManager) {
        this.punches = punches;
        this.attempts = attempts;
        this.days = days;
        this.requests = requests;
        this.audits = audits;
        this.requestViews = requestViews;
        this.aggregation = aggregation;
        this.codes = codes;
        this.context = context;
        this.calendar = calendar;
        this.notifier = notifier;
        this.support = support;
        this.write = new TransactionTemplate(transactionManager);
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    public DayRecord day(String tenantId, SchoolScope scope, String userId, LocalDate date) {
        return readOnly.execute(status -> view(tenantId, userId, date, schoolOf(tenantId, scope, userId, date)));
    }

    public DayRecord correct(String tenantId, SchoolScope scope, String actorId, String userId, LocalDate date,
            DayCorrectionCommand command) {
        if (command == null || command.inTime() == null && command.outTime() == null) {
            throw AdminSupport.bad("TIME_REQUIRED", "Nhập giờ vào hoặc giờ ra");
        }
        String reason = AdminSupport.text(command.reason(), REASON_MAX, "REASON_REQUIRED", "Nhập lý do sửa công");
        if (actorId.equals(userId)) throw AdminSupport.conflict("OWN_DAY", "Bạn không tự sửa công của mình được");
        // read before the transaction opens: no second pooled connection inside it
        Optional<List<TeacherPeriod>> periods = calendar.read(tenantId, userId, date, date);
        return write.execute(status -> {
            String schoolId = schoolOf(tenantId, scope, userId, date);
            // the counter row lock taken here also serialises punches of the tenant-day, so the reads below are current
            String code = codes.next(tenantId, date);
            return apply(tenantId, actorId, userId, date, schoolId, command, reason, code, periods);
        });
    }

    private DayRecord apply(String tenantId, String actorId, String userId, LocalDate date, String schoolId,
            DayCorrectionCommand c, String reason, String firstCode, Optional<List<TeacherPeriod>> periods) {
        TkShift shift = context.shiftFor(tenantId, schoolId, date).orElse(null);
        List<TkPunch> all = punchesOf(tenantId, userId, date);
        refuse(blockCode(tenantId, schoolId, date, shift, requests.findApprovedOnForUser(tenantId, userId, date)));
        LocalTime in = c.inTime() != null ? c.inTime() : time(DayAggregationService.firstIn(all));
        LocalTime out = c.outTime() != null ? c.outTime() : time(DayAggregationService.latestOut(all));
        if (in != null && out != null && !in.isBefore(out)) {
            throw AdminSupport.bad("INVALID_TIME", "Giờ ra phải sau giờ vào");
        }
        Instant now = support.clock().instant();
        for (LocalTime time : new LocalTime[] {c.inTime(), c.outTime()}) {
            if (time != null && at(date, time).isAfter(now)) throw AdminSupport.bad("INVALID_TIME", "Giờ này chưa tới");
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", reason);
        detail.put("before", snapshot(tenantId, userId, date, all));
        if (c.inTime() != null) {
            replace(all, PunchDirection.IN, c.inTime(), tenantId, schoolId, userId, date, shift, actorId, reason, firstCode, now);
        }
        if (c.outTime() != null) {
            replace(all, PunchDirection.OUT, c.outTime(), tenantId, schoolId, userId, date, shift, actorId, reason,
                    c.inTime() == null ? firstCode : codes.next(tenantId, date), now);
        }
        punches.flush(); // the aggregation re-reads the day's punches
        aggregation.recompute(tenantId, userId, date, periods);
        days.flush();
        TkDay row = days.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date).orElseThrow();
        detail.put("after", snapshot(tenantId, userId, date, punchesOf(tenantId, userId, date)));
        support.audit(tenantId, actorId, ACTION, TARGET, row.getId(), detail);
        notifier.dayCorrected(tenantId, userId, row.getId(), now.toEpochMilli(), date, reason);
        return view(tenantId, userId, date, schoolId);
    }

    /** The counted punches of {@code direction} become REJECTED with the reason, and the corrected time takes their place. */
    private void replace(List<TkPunch> all, PunchDirection direction, LocalTime time, String tenantId, String schoolId,
            String userId, LocalDate date, TkShift shift, String actorId, String reason, String code, Instant now) {
        boolean remote = false;
        for (TkPunch old : all) {
            if (old.getDirection() != direction || old.getStatus() == PunchStatus.REJECTED) continue;
            remote |= Boolean.TRUE.equals(old.getRemote());
            old.setStatus(PunchStatus.REJECTED);
            old.setReviewDecision(ReviewDecision.REJECT);
            old.setReviewedBy(actorId);
            old.setReviewedAt(now);
            old.setReviewNote(reason);
        }
        TkPunch punch = new TkPunch();
        punch.setTenantId(tenantId);
        punch.setSchoolId(schoolId);
        punch.setCode(code);
        punch.setUserId(userId);
        punch.setShiftId(shift.getId());
        punch.setWorkDate(date);
        punch.setDirection(direction);
        punch.setServerTime(at(date, time));
        punch.setStatus(PunchStatus.VALID);
        punch.setMethod(METHOD);
        punch.setRemote(remote);
        punch.setReason(reason);
        punch.setReviewedBy(actorId);
        punch.setReviewedAt(now);
        punch.setIdempotencyKey("admin-" + IdGenerator.newId());
        punches.save(punch);
    }

    private static void refuse(String blockCode) {
        if (blockCode == null) return;
        switch (blockCode) {
            case "PERIOD_LOCKED" -> throw WorkContextResolver.periodLocked();
            case "FUTURE_DAY" -> throw AdminSupport.conflict(blockCode, "Ngày này chưa tới");
            case "NO_SHIFT" -> throw AdminSupport.conflict(blockCode, "Ngày này không có ca làm việc");
            default -> throw AdminSupport.conflict(blockCode,
                    "Ngày này đã có đơn nghỉ hoặc công tác được duyệt. Thu hồi đơn đó trước rồi mới sửa công");
        }
    }

    private String blockCode(String tenantId, String schoolId, LocalDate date, TkShift shift, List<TkRequest> approved) {
        if (date.isAfter(support.today())) return "FUTURE_DAY";
        if (context.isLocked(tenantId, schoolId, date)) return "PERIOD_LOCKED";
        if (shift == null) return "NO_SHIFT";
        // leave and business decide the day before any punch does (a half day too), so a corrected time would do nothing
        boolean decided = approved.stream().anyMatch(r -> r.getType() == RequestType.LEAVE || r.getType() == RequestType.BUSINESS);
        return decided ? "APPROVED_REQUEST" : null;
    }

    private DayRecord view(String tenantId, String userId, LocalDate date, String schoolId) {
        List<TkPunch> all = punchesOf(tenantId, userId, date);
        TkDay row = days.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date).orElse(null);
        TkShift shift = context.shiftFor(tenantId, schoolId, date).orElse(null);
        List<TkRequest> approved = requests.findApprovedOnForUser(tenantId, userId, date);
        ApprovedTiming timing = new ApprovedTiming(approved);
        List<TkAuditLog> changes = row == null ? List.of()
                : audits.findByTenantIdAndTargetTypeAndTargetIdOrderByAtDesc(tenantId, TARGET, row.getId());
        Set<String> people = new HashSet<>(Set.of(userId));
        all.stream().map(TkPunch::getReviewedBy).filter(Objects::nonNull).forEach(people::add);
        changes.forEach(c -> people.add(c.getActorId()));
        Map<String, String> names = support.names(tenantId, people);
        return new DayRecord(userId, names.get(userId), schoolId, date, row == null ? null : row.getStatus(),
                row == null ? "" : TimesheetService.code(row), row == null ? null : row.getWorkUnits(),
                row == null ? 0 : row.getLateMinutes(), row == null ? 0 : row.getEarlyMinutes(),
                row == null ? null : row.getMissing(), shift == null ? null : shift.getStartTime(),
                shift == null ? null : shift.getEndTime(),
                DayAggregationService.firstIn(all).map(TkPunch::getServerTime).orElse(null),
                DayAggregationService.latestOut(all).map(TkPunch::getServerTime).orElse(null),
                all.stream().map(p -> new DayPunch(p.getId(), p.getDirection(), p.getServerTime(), p.getStatus(), p.getMethod(),
                        p.getReviewNote() != null ? p.getReviewNote() : p.getReason(),
                        p.getReviewedBy() == null ? null : names.get(p.getReviewedBy()))).toList(),
                attempts.findByTenantIdAndUserIdAndWorkDateOrderByTappedAtAsc(tenantId, userId, date).stream()
                        .map(a -> new PunchAttempt(a.getDirection(), a.getTappedAt(), a.getCreatedAt().toInstant(), a.getReason()))
                        .toList(),
                requestViews.many(tenantId, approved),
                changes.stream().map(c -> new DayChange(c.getAt(), names.get(c.getActorId()), c.getAction(), c.getDetail())).toList(),
                blockCode(tenantId, schoolId, date, shift, approved),
                row != null && timing.lateApproved(row), row != null && timing.earlyApproved(row));
    }

    /** The school the day counts for (a punch's school wins, as in the aggregation); 404 outside the tenant, 403 outside the scope. */
    private String schoolOf(String tenantId, SchoolScope scope, String userId, LocalDate date) {
        if (support.names(tenantId, List.of(userId)).isEmpty()) throw AdminSupport.notFound("Không tìm thấy nhân viên");
        String schoolId = punchesOf(tenantId, userId, date).stream().map(TkPunch::getSchoolId).filter(Objects::nonNull).findFirst()
                .or(() -> context.schoolOf(tenantId, userId, date))
                .orElseThrow(() -> AdminSupport.conflict("NO_SCHOOL", "Người này chưa thuộc cơ sở nào có chấm công"));
        scope.require(schoolId);
        return schoolId;
    }

    private Map<String, Object> snapshot(String tenantId, String userId, LocalDate date, List<TkPunch> all) {
        TkDay row = days.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date).orElse(null);
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("in", text(time(DayAggregationService.firstIn(all))));
        state.put("out", text(time(DayAggregationService.latestOut(all))));
        state.put("code", row == null ? "" : TimesheetService.code(row));
        state.put("units", row == null ? null : row.getWorkUnits().stripTrailingZeros().toPlainString());
        return state;
    }

    private List<TkPunch> punchesOf(String tenantId, String userId, LocalDate date) {
        return punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(tenantId, userId, date);
    }

    private static String text(LocalTime time) {
        return time == null ? null : time.truncatedTo(ChronoUnit.MINUTES).toString();
    }

    private static LocalTime time(Optional<TkPunch> punch) {
        return punch.map(p -> LocalTime.ofInstant(p.getServerTime(), WorkContextResolver.ZONE)).orElse(null);
    }

    private static Instant at(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(WorkContextResolver.ZONE).toInstant();
    }
}
