package com.erg.ergspringboot.timekeeping.internal.me;

import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.calendar.TeacherPeriod;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.timekeeping.Missing;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.RequestStatus;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.DayDetailView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.DayPunchView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.MonthDayView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.MonthView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PeriodView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.ShiftView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.TodayView;
import com.erg.ergspringboot.timekeeping.TimingExcuse;
import com.erg.ergspringboot.timekeeping.internal.day.ApprovedTiming;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.request.LeaveBalanceService;
import com.erg.ergspringboot.timekeeping.internal.evidence.FaceConsentService;
import com.erg.ergspringboot.timekeeping.internal.evidence.PunchPhotoService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchService;
import com.erg.ergspringboot.timekeeping.internal.rules.ExplanationSuggester;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchService;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchWindow;
import com.erg.ergspringboot.timekeeping.internal.schedule.ShiftRules;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of "my timekeeping": today, the month and one day. Every query is scoped to the caller. */
@Service
@Transactional(readOnly = true)
public class SelfViewService {

    private static final int MAX_ACCURACY_M = 100;

    private final WorkContextResolver context;
    private final TkPunchRepository punches;
    private final TkDayRepository days;
    private final TkRequestRepository requests;
    private final FaceConsentService consents;
    private final PunchPhotoService photos;
    private final CalendarReadPort calendar;
    private final LeaveBalanceService leaveBalance;
    private final PunchReminders reminders;
    private final SchoolPunchService schoolPunches;
    private final Clock clock;

    SelfViewService(WorkContextResolver context, TkPunchRepository punches, TkDayRepository days,
            TkRequestRepository requests, FaceConsentService consents,
            PunchPhotoService photos, CalendarReadPort calendar, LeaveBalanceService leaveBalance, PunchReminders reminders,
            SchoolPunchService schoolPunches, Clock clock) {
        this.context = context;
        this.punches = punches;
        this.days = days;
        this.requests = requests;
        this.consents = consents;
        this.photos = photos;
        this.calendar = calendar;
        this.leaveBalance = leaveBalance;
        this.reminders = reminders;
        this.schoolPunches = schoolPunches;
        this.clock = clock;
    }

    public TodayView today(String tenantId, String userId) {
        Instant now = clock.instant();
        LocalDate date = LocalDate.ofInstant(now, WorkContextResolver.ZONE);
        List<PeriodView> periods = dayPeriods(tenantId, userId, date);
        boolean consented = consents.hasConsent(tenantId, userId);
        Optional<String> school = context.schoolOf(tenantId, userId, date);
        // remote=true and requireFace=false so the current frontend skips GPS and camera; punches are not marked remote
        if (school.isEmpty()) {
            return new TodayView(date, now, null, List.of(), false, false, consented, true, MAX_ACCURACY_M,
                    null, null, periods, null, false, null, "NO_SHIFT",
                    "Bạn chưa được xếp ca chấm công, liên hệ Phòng đào tạo", null, null, false, null,
                    schoolPunches.today(tenantId, userId));
        }
        String schoolId = school.get();
        TkShift shift = context.shiftFor(tenantId, schoolId, date).orElse(null);
        TkPolicy policy = context.policyFor(tenantId, schoolId, date);
        List<TkPunch> today = punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(tenantId, userId, date);
        Map<String, String> siteNames = siteNames(tenantId, schoolId);
        Optional<TkPunch> in = DayAggregationService.firstIn(today);
        Optional<TkPunch> out = DayAggregationService.latestOut(today);
        boolean locked = context.isLocked(tenantId, schoolId, date);
        PunchWindow window = shift == null ? null : PunchWindow.of(date, shift, policy);
        Next next = next(window, LocalDateTime.ofInstant(now, WorkContextResolver.ZONE), in.isPresent(), out.isPresent(),
                locked);
        return new TodayView(date, now, shift(shift),
                context.activeSites(tenantId, schoolId).stream().map(WorkContextResolver::siteView).toList(),
                false, policy.getAllowOutside(), consented, true, MAX_ACCURACY_M,
                in.map(p -> PunchService.view(p, siteNames.get(p.getSiteId()))).orElse(null),
                out.map(p -> PunchService.view(p, siteNames.get(p.getSiteId()))).orElse(null),
                periods, shift == null ? null : shift.getEndTime(), locked, next.direction(), next.code(), next.reason(),
                window == null ? null : window.hhmm(window.inOpens()),
                window == null ? null : window.hhmm(window.outCloses()), false,
                next.code() != null ? null : reminder(tenantId, userId, schoolId, shift, policy, in.isPresent(), now),
                schoolPunches.today(tenantId, userId));
    }

    /** The overdue punch, unless leave, a business trip or a day off excuses it. Only for a punch that is open now. */
    private PunchDirection reminder(String tenantId, String userId, String schoolId, TkShift shift, TkPolicy policy,
            boolean in, Instant now) {
        LocalDateTime local = LocalDateTime.ofInstant(now, WorkContextResolver.ZONE);
        LocalDate date = local.toLocalDate();
        return PunchReminders.due(shift, policy, in, false, local)
                .filter(due -> requests.findApprovedOnForUser(tenantId, userId, date).stream()
                        .noneMatch(PunchReminders::excuses))
                .filter(due -> !reminders.dayOff(tenantId, schoolId, date, shift))
                .map(PunchReminders.Due::direction).orElse(null);
    }

    private record Next(PunchDirection direction, String code, String reason) {}

    /** What the punch button does now, and why it cannot when it cannot. */
    private static Next next(PunchWindow window, LocalDateTime now, boolean in, boolean out, boolean locked) {
        if (window == null) {
            return new Next(null, "NO_SHIFT", "Hôm nay không có ca làm việc. Nếu bạn vẫn đi làm, liên hệ Phòng đào tạo");
        }
        // no IN once the shift is over: the only punch left is the OUT
        PunchDirection direction = out ? null
                : in || now.isAfter(window.inCloses()) ? PunchDirection.OUT : PunchDirection.IN;
        if (locked) return new Next(direction, "PERIOD_LOCKED", "Kỳ công đã chốt, liên hệ Phòng đào tạo");
        if (out) return new Next(null, "ALREADY_OUT", "Bạn đã chấm ra hôm nay");
        String refused = window.refusal(direction, now);
        if (refused == null) return new Next(direction, null, null);
        return new Next(direction, now.isBefore(window.opens(direction)) ? "NOT_OPEN_YET" : "WINDOW_CLOSED", refused);
    }

    public MonthView month(String tenantId, String userId, YearMonth period) {
        LocalDate from = period.atDay(1);
        LocalDate to = period.atEndOfMonth();
        List<TkDay> dayRows = days.findByTenantIdAndUserIdAndWorkDateBetweenOrderByWorkDateAsc(tenantId, userId, from, to);
        Map<LocalDate, List<TkPunch>> punchesByDay = punches
                .findByTenantIdAndUserIdAndWorkDateBetweenOrderByServerTimeAscCodeAsc(tenantId, userId, from, to).stream()
                .collect(Collectors.groupingBy(TkPunch::getWorkDate));
        ApprovedTiming timing = new ApprovedTiming(requests.findApprovedBetween(tenantId, List.of(userId), from, to));
        List<PeriodView> periods = periods(tenantId, userId, from, to);
        Map<LocalDate, Long> periodsByDay = periods.stream()
                .collect(Collectors.groupingBy(p -> LocalDate.ofInstant(p.start(), WorkContextResolver.ZONE), Collectors.counting()));
        List<MonthDayView> dayViews = dayRows.stream()
                .map(d -> monthDay(d, punchesByDay.getOrDefault(d.getWorkDate(), List.of()),
                        periodsByDay.getOrDefault(d.getWorkDate(), 0L).intValue(), timing.excuse(d)))
                .toList();
        BigDecimal actual = dayRows.stream().map(TkDay::getWorkUnits).reduce(BigDecimal.ZERO, BigDecimal::add);
        int lateCount = (int) dayRows.stream().filter(timing::countsLate).count();
        int lateMinutes = dayRows.stream().filter(timing::countsLate).mapToInt(TkDay::getLateMinutes).sum();

        Optional<String> school = context.schoolOf(tenantId, userId, to);
        LocalDate lockMonth = period.plusMonths(1).atDay(1);
        TkPolicy policy = context.policyFor(tenantId, school.orElse(""), lockMonth);
        BigDecimal standard = school
                .map(s -> ShiftRules.standardUnits(context.shiftsOf(tenantId, s), from, to))
                .orElse(BigDecimal.ZERO);
        BigDecimal leaveRemaining = leaveBalance.annualBalance(tenantId, userId, period.getYear(), school.orElse(null));
        int lockDay = Math.min(policy.getLockDayOfMonth(), period.plusMonths(1).lengthOfMonth());
        return new MonthView(period.toString(), WorkContextResolver.units(actual), WorkContextResolver.units(standard), lateCount, lateMinutes,
                leaveRemaining, requests.countByTenantIdAndUserIdAndStatus(tenantId, userId, RequestStatus.PENDING),
                periods.size(), dayViews, period.plusMonths(1).atDay(lockDay),
                school.map(s -> context.isLocked(tenantId, s, from)).orElse(false));
    }

    private static MonthDayView monthDay(TkDay day, List<TkPunch> dayPunches, int periodCount, TimingExcuse excuse) {
        return new MonthDayView(day.getWorkDate(), day.getStatus(), day.getWorkUnits(), flags(day.getRemote(), dayPunches),
                day.getLeaveKind(), DayAggregationService.firstIn(dayPunches).map(TkPunch::getServerTime).orElse(null),
                DayAggregationService.latestOut(dayPunches).map(TkPunch::getServerTime).orElse(null), periodCount, excuse);
    }

    public DayDetailView day(ErgPrincipal principal, LocalDate date) {
        String tenantId = principal.tenantId();
        String userId = principal.userId();
        List<TkPunch> dayPunches = punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(tenantId, userId, date);
        Optional<TkDay> day = days.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date);
        Optional<String> school = context.schoolOf(tenantId, userId, date);
        TkShift shift = school.flatMap(s -> context.shiftFor(tenantId, s, date)).orElse(null);
        TkPolicy policy = context.policyFor(tenantId, school.orElse(""), date);
        Map<String, String> siteNames = school.map(s -> siteNames(tenantId, s)).orElse(Map.of());
        Function<TkPunch, DayPunchView> withPhoto = p -> new DayPunchView(
                PunchService.view(p, siteNames.get(p.getSiteId())),
                p.getPhotoKey() == null ? null : photos.photoUrl(principal, p.getId()).map(Object::toString).orElse(null),
                p.getPhotoPurgedAt() != null);
        ApprovedTiming timing = new ApprovedTiming(requests.findApprovedOnForUser(tenantId, userId, date));
        List<PeriodView> periods = dayPeriods(tenantId, userId, date);
        Missing missing = day.map(TkDay::getMissing).orElse(null);
        YearMonth month = YearMonth.from(date);
        long usedExplanations = requests.countActiveExplanations(tenantId, userId, month.atDay(1), month.atEndOfMonth());
        Optional<LocalTime> lastPeriodEnd = periods.stream().reduce((a, b) -> b)
                .map(p -> LocalTime.ofInstant(p.end(), WorkContextResolver.ZONE));
        return new DayDetailView(date, day.map(TkDay::getStatus).orElse(null), shift(shift),
                DayAggregationService.firstIn(dayPunches).map(withPhoto).orElse(null),
                DayAggregationService.latestOut(dayPunches).map(withPhoto).orElse(null),
                dayPunches.stream().map(withPhoto).toList(),
                missing, missingReason(missing, shift == null ? null : PunchWindow.of(date, shift, policy)), periods,
                day.map(TkDay::getWorkUnits).orElse(null),
                day.map(TkDay::getLateMinutes).orElse(0), day.map(TkDay::getEarlyMinutes).orElse(0),
                day.map(TkDay::getRemote).orElse(false),
                shift == null ? null : ExplanationSuggester.suggestOut(shift.getEndTime(), lastPeriodEnd),
                (int) Math.max(0, policy.getExplanationsPerMonth() - usedExplanations),
                flags(day.map(TkDay::getRemote).orElse(false), dayPunches),
                day.map(TkDay::getLeaveKind).orElse(null),
                day.map(timing::lateApproved).orElse(false), day.map(timing::earlyApproved).orElse(false));
    }

    private List<PeriodView> dayPeriods(String tenantId, String userId, LocalDate date) {
        List<TeacherPeriod> found = calendar.teacherPeriods(tenantId, userId, date, date);
        if (found.isEmpty()) return List.of();
        Map<String, String> schools = context.schoolNames(tenantId);
        return found.stream().map(p -> new PeriodView(p.start(), p.end(), p.className(), p.subject(), p.room(),
                p.schoolId() == null ? null : schools.get(p.schoolId()), p.levelName())).toList();
    }

    private List<PeriodView> periods(String tenantId, String userId, LocalDate from, LocalDate to) {
        List<TeacherPeriod> found = calendar.teacherPeriods(tenantId, userId, from, to);
        return found.stream().map(p -> new PeriodView(p.start(), p.end(), p.className(), p.subject(), p.room())).toList();
    }

    private Map<String, String> siteNames(String tenantId, String schoolId) {
        return context.activeSites(tenantId, schoolId).stream()
                .collect(Collectors.toMap(TkSite::getId, TkSite::getName));
    }

    private static List<String> flags(Boolean remote, List<TkPunch> dayPunches) {
        List<String> flags = new ArrayList<>();
        if (Boolean.TRUE.equals(remote)) flags.add("REMOTE");
        for (PunchStatus status : List.of(PunchStatus.FLAGGED, PunchStatus.PENDING_REVIEW)) {
            if (dayPunches.stream().anyMatch(p -> p.getStatus() == status)) flags.add(status.name());
        }
        return flags;
    }

    private static String missingReason(Missing missing, PunchWindow window) {
        if (missing == null) return null;
        if (missing == Missing.IN) return "Không có lượt chấm vào";
        if (window == null) return "Không có lượt chấm ra";
        return "Không có lượt chấm ra trong " + window.hhmm(window.inCloses()) + "–" + window.hhmm(window.outCloses());
    }

    private static ShiftView shift(TkShift s) {
        return s == null ? null : new ShiftView(s.getId(), s.getName(), s.getStartTime(), s.getEndTime(), s.getWorkUnits());
    }
}
