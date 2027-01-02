package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.timekeeping.DayStatus;
import com.erg.ergspringboot.timekeeping.LeaveKind;
import com.erg.ergspringboot.timekeeping.PeriodStage;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayCell;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Timesheet;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetAll;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetAllRow;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetIssues;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetRow;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetSchool;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetSchoolPart;
import com.erg.ergspringboot.timekeeping.TimingExcuse;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.day.ApprovedTiming;
import com.erg.ergspringboot.timekeeping.internal.schedule.ShiftRules;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.internal.teaching.TeachingHoursService;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.users.persistence.EmployeeProfile;
import com.erg.ergspringboot.users.persistence.EmployeeProfileRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A02 month sheet of one school. Roster = active timekeeping.self holders of the school plus anyone with a day
 * row in the month; one day-row query for the page. Symbols (plan "Ký hiệu bảng công"): X FULL, M LATE_EARLY,
 * ½ HALF, P paid leave (ANNUAL / PAID_PERSONAL), Ô SICK, CT BUSINESS, KC MISSING_PUNCH / ABSENT_UNPAID, KP UNPAID
 * leave, L HOLIDAY (a paid day off: 1 công), KL UNPAID_OFF (0 công), "" OFF. A paid day off counts 1 công and stays in
 * {@code standardDays}; one on a weekday without a shift has no row and carries 0 công, so it is never paid twice.
 */
@Service
public class TimesheetService {

    private static final int MAX_SIZE = 200;
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private final UserRepository users;
    private final EmployeeProfileRepository profiles;
    private final WorkContextResolver context;
    private final TkDayRepository days;
    private final TkRequestRepository requests;
    private final AdminSupport support;
    private final TeachingHoursService teaching;

    TimesheetService(UserRepository users, EmployeeProfileRepository profiles, WorkContextResolver context,
            TkDayRepository days, TkRequestRepository requests, AdminSupport support, TeachingHoursService teaching) {
        this.teaching = teaching;
        this.users = users;
        this.profiles = profiles;
        this.context = context;
        this.days = days;
        this.requests = requests;
        this.support = support;
    }

    @Transactional(readOnly = true)
    public Timesheet timesheet(String tenantId, String schoolId, String period, String team, String q, int page,
            int size) {
        return timesheet(tenantId, SchoolScope.TENANT, schoolId, period, team, q, page, size);
    }

    @Transactional(readOnly = true)
    public Timesheet timesheet(String tenantId, SchoolScope scope, String schoolId, String period, String team,
            String q, int page, int size) {
        YearMonth month = AdminSupport.period(period);
        support.requireSchool(tenantId, scope, schoolId);
        int pageSize = Math.max(1, Math.min(size, MAX_SIZE));
        int pageNo = Math.max(0, page);
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        LocalDate today = support.today();
        LocalDate rosterDate = today.isBefore(from) ? from : today.isAfter(to) ? to : today;

        Set<String> ids = new LinkedHashSet<>();
        context.schoolsOf(tenantId, users.findActiveUserIdsHoldingPermission(tenantId, AdminSupport.SELF, rosterDate),
                rosterDate)
                .forEach((user, school) -> {
                    if (schoolId.equals(school)) ids.add(user);
                });
        ids.addAll(days.findUserIdsWithRows(tenantId, schoolId, from, to));
        Map<String, String> names = support.names(tenantId, ids);
        Map<String, EmployeeProfile> profileOf = profilesOf(tenantId, ids);
        List<String> people = people(ids, names, profileOf, team, q);
        List<String> pageIds = people.stream().skip((long) pageNo * pageSize).limit(pageSize).toList();
        Map<String, List<TkDay>> rowsOf = pageIds.isEmpty() ? Map.of()
                : days.findByTenantIdAndSchoolIdAndUserIdInAndWorkDateBetween(tenantId, schoolId, pageIds, from, to)
                        .stream().collect(Collectors.groupingBy(TkDay::getUserId));
        Function<String, List<TkShift>> shiftsOf = shiftsOf(tenantId);
        ApprovedTiming timing = new ApprovedTiming(requests.findApprovedTiming(tenantId, from, to));
        List<TimesheetRow> rows = pageIds.stream().map(u -> row(u, names.get(u), profileOf.get(u),
                rowsOf.getOrDefault(u, List.of()), month, shiftsOf, timing)).toList();

        PeriodStage stage = stage(tenantId, schoolId, from, to, today);
        LocalDate lockDay = month.plusMonths(1).atDay(1);
        LocalDate reviewUntil = lockDay.withDayOfMonth(context.policyFor(tenantId, schoolId, lockDay).getLockDayOfMonth());
        TimesheetIssues issues = new TimesheetIssues(
                days.countByTenantIdAndSchoolIdAndStatusInAndWorkDateBetween(tenantId, schoolId,
                        List.of(DayStatus.MISSING_PUNCH, DayStatus.ABSENT_UNPAID),
                        from, to),
                requests.countPendingTouching(tenantId, schoolId, from, to));
        return new Timesheet(schoolId, month.toString(), standardDays(shiftsOf.apply(schoolId), month),
                standardUnits(shiftsOf.apply(schoolId), month), stage, reviewUntil,
                issues, rows, pageNo, pageSize, people.size());
    }

    /**
     * Read-only merge of the month over every school of {@code scope}: one row per person with the same totals as the
     * per-school sheet (same {@link #row}), split by school. Teaching periods come from the teaching-hours monthly
     * table (whole month of the published timetable, or its snapshot once closed), not from the day rows, so they
     * equal that screen. Nothing here locks or writes; each school keeps its own stage.
     * shortcut: unpaged (totals only, no day cells), page it if a tenant grows past a few thousand people.
     */
    @Transactional(readOnly = true)
    public TimesheetAll all(String tenantId, SchoolScope scope, String period, String team, String q) {
        YearMonth month = AdminSupport.period(period);
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        LocalDate today = support.today();
        LocalDate rosterDate = today.isBefore(from) ? from : today.isAfter(to) ? to : today;
        Map<String, String> schoolNames = support.schoolNames(tenantId, scope);

        // one school's roster rule (its timekeeping.self holders plus anyone with a day row there), then its teachers
        Map<String, Set<String>> rosterOf = new HashMap<>();
        context.schoolsOf(tenantId, users.findActiveUserIdsHoldingPermission(tenantId, AdminSupport.SELF, rosterDate),
                rosterDate)
                .forEach((user, school) -> {
                    if (schoolNames.containsKey(school)) rosterOf.computeIfAbsent(school, k -> new LinkedHashSet<>()).add(user);
                });
        List<TkDay> monthRows = (scope.wide() ? days.findByTenantIdAndWorkDateBetween(tenantId, from, to)
                : days.findByTenantIdAndSchoolIdInAndWorkDateBetween(tenantId, scope.schools(), from, to)).stream()
                .filter(d -> schoolNames.containsKey(d.getSchoolId())).toList();
        Map<String, List<TkDay>> rowsOf = monthRows.stream().collect(Collectors.groupingBy(TkDay::getUserId));
        monthRows.forEach(d -> rosterOf.computeIfAbsent(d.getSchoolId(), k -> new LinkedHashSet<>()).add(d.getUserId()));
        Map<String, Map<String, int[]>> taught = teaching.monthTotalsBySchool(tenantId, month, scope.schools());

        // a teacher of the timetable shows even off the roster, as on the teaching-hours screen
        taught.forEach((user, bySchool) -> bySchool.keySet().stream().filter(schoolNames::containsKey)
                .forEach(school -> rosterOf.computeIfAbsent(school, k -> new LinkedHashSet<>()).add(user)));
        Set<String> ids = rosterOf.values().stream().flatMap(Set::stream).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, String> names = support.names(tenantId, ids);
        Map<String, EmployeeProfile> profileOf = profilesOf(tenantId, ids);
        Function<String, List<TkShift>> shiftsOf = shiftsOf(tenantId);
        ApprovedTiming timing = new ApprovedTiming(requests.findApprovedTiming(tenantId, from, to));
        List<TimesheetAllRow> rows = people(ids, names, profileOf, team, q).stream().map(u -> {
            List<TkDay> mine = rowsOf.getOrDefault(u, List.of());
            Map<String, int[]> periods = taught.getOrDefault(u, Map.of());
            List<TimesheetSchoolPart> parts = schoolNames.keySet().stream()
                    .filter(s -> rosterOf.getOrDefault(s, Set.of()).contains(u))
                    .map(s -> {
                        TimesheetRow at = row(u, null, null, mine.stream().filter(d -> s.equals(d.getSchoolId())).toList(), month,
                                shiftsOf, timing);
                        int[] p = periods.getOrDefault(s, new int[2]);
                        return new TimesheetSchoolPart(s, at.work(), at.late(), at.leave(), at.kpKc(), p[0], p[1],
                                at.deductMinutes());
                    }).toList();
            TimesheetRow total = row(u, names.get(u), profileOf.get(u), mine, month, shiftsOf, timing);
            return new TimesheetAllRow(u, total.name(), total.employeeCode(), total.team(), total.work(), total.late(),
                    total.leave(), total.kpKc(), parts.stream().mapToInt(TimesheetSchoolPart::periods).sum(),
                    parts.stream().mapToInt(TimesheetSchoolPart::assistantPeriods).sum(), total.deductMinutes(), parts);
        }).toList();

        LocalDate lockDay = month.plusMonths(1).atDay(1);
        List<TimesheetSchool> schools = schoolNames.entrySet().stream().filter(s -> rosterOf.containsKey(s.getKey()))
                .map(s -> new TimesheetSchool(s.getKey(), s.getValue(), stage(tenantId, s.getKey(), from, to, today),
                        lockDay.withDayOfMonth(context.policyFor(tenantId, s.getKey(), lockDay).getLockDayOfMonth()),
                        standardDays(shiftsOf.apply(s.getKey()), month), standardUnits(shiftsOf.apply(s.getKey()), month),
                        rosterOf.get(s.getKey()).size())).toList();
        return new TimesheetAll(month.toString(), schools, rows);
    }

    private PeriodStage stage(String tenantId, String schoolId, LocalDate from, LocalDate to, LocalDate today) {
        return context.isLocked(tenantId, schoolId, from) ? PeriodStage.LOCKED
                : today.isAfter(to) ? PeriodStage.REVIEW : PeriodStage.COLLECT;
    }

    private Map<String, EmployeeProfile> profilesOf(String tenantId, Set<String> ids) {
        return ids.isEmpty() ? Map.of() : profiles.findByTenantIdAndUserIdIn(tenantId, ids).stream()
                .collect(Collectors.toMap(EmployeeProfile::getUserId, Function.identity(), (a, b) -> a));
    }

    /** {@code ids} narrowed to a team and a name / employee-code search, by name. */
    private static List<String> people(Set<String> ids, Map<String, String> names, Map<String, EmployeeProfile> profileOf,
            String team, String q) {
        String needle = q == null || q.isBlank() ? null : fold(q.strip());
        return ids.stream()
                .filter(u -> team == null || team.isBlank() || profileOf.containsKey(u)
                        && team.equals(profileOf.get(u).getDepartmentId()))
                .filter(u -> needle == null || fold(names.getOrDefault(u, "")).contains(needle)
                        || profileOf.containsKey(u) && fold(profileOf.get(u).getEmployeeCode()).contains(needle))
                .sorted(Comparator.comparing((String u) -> fold(names.getOrDefault(u, ""))).thenComparing(u -> u))
                .toList();
    }

    /** Each school's shifts, read once per request. */
    private Function<String, List<TkShift>> shiftsOf(String tenantId) {
        Map<String, List<TkShift>> loaded = new HashMap<>();
        return school -> loaded.computeIfAbsent(school, s -> context.shiftsOf(tenantId, s));
    }

    /** Working days of the month from the shift weekdays; a paid day off is a working day. */
    private static int standardDays(List<TkShift> shifts, YearMonth month) {
        return (int) month.atDay(1).datesUntil(month.atEndOfMonth().plusDays(1))
                .filter(d -> ShiftRules.standardShiftOn(shifts, d).isPresent()).count();
    }

    private static BigDecimal standardUnits(List<TkShift> shifts, YearMonth month) {
        return WorkContextResolver.units(
                ShiftRules.standardUnits(shifts, month.atDay(1), month.atEndOfMonth()));
    }

    static String code(TkDay day) {
        return switch (day.getStatus()) {
            case FULL -> "X";
            case LATE_EARLY -> "M";
            case HALF -> "½";
            case LEAVE -> day.getLeaveKind() == LeaveKind.UNPAID ? "KP" : "P";
            case SICK -> "Ô";
            case BUSINESS -> "CT";
            case MISSING_PUNCH, ABSENT_UNPAID -> "KC";
            case HOLIDAY -> "L";
            case UNPAID_OFF -> "KL";
            case OFF -> "";
        };
    }

    private static TimesheetRow row(String userId, String name, EmployeeProfile profile, List<TkDay> rows,
            YearMonth month, Function<String, List<TkShift>> shiftsOf, ApprovedTiming timing) {
        Map<Integer, String> codes = rows.stream()
                .collect(Collectors.toMap(d -> d.getWorkDate().getDayOfMonth(), TimesheetService::code, (a, b) -> a));
        Map<Integer, TimingExcuse> excuses = new HashMap<>();
        rows.forEach(d -> excuses.putIfAbsent(d.getWorkDate().getDayOfMonth(), timing.excuse(d)));
        List<DayCell> cells = new ArrayList<>();
        for (int d = 1; d <= month.lengthOfMonth(); d++) cells.add(new DayCell(d, codes.getOrDefault(d, ""), excuses.get(d)));
        BigDecimal work = BigDecimal.ZERO;
        BigDecimal leave = BigDecimal.ZERO;
        BigDecimal kpKc = BigDecimal.ZERO;
        int late = 0;
        int periods = 0;
        int deduct = 0;
        for (TkDay day : rows) {
            work = work.add(day.getWorkUnits());
            periods += day.getPeriods();
            deduct += day.getDeductMinutes();
            if (timing.countsLate(day)) late++; // same rule as the today dashboard
            boolean unpaid = day.getLeaveKind() == LeaveKind.UNPAID;
            // a day without a shift weighs 1, as a school-shift day does
            BigDecimal units = ShiftRules.shiftOn(shiftsOf.apply(day.getSchoolId()), day.getWorkDate())
                    .map(ShiftRules::leaveUnits).orElse(BigDecimal.ONE);
            switch (day.getStatus()) {
                case LEAVE -> {
                    if (unpaid) kpKc = kpKc.add(units);
                    else leave = leave.add(units);
                }
                case SICK -> leave = leave.add(units);
                case HALF -> {
                    if (unpaid) kpKc = kpKc.add(units.multiply(HALF));
                    else leave = leave.add(units.multiply(HALF));
                }
                case MISSING_PUNCH, ABSENT_UNPAID, UNPAID_OFF -> kpKc = kpKc.add(units);
                default -> { }
            }
        }
        return new TimesheetRow(userId, name, profile == null ? null : profile.getEmployeeCode(),
                profile == null ? null : profile.getDepartmentId(), cells, WorkContextResolver.units(work), late,
                WorkContextResolver.units(leave), WorkContextResolver.units(kpKc), periods, deduct);
    }

    /** Lower case without Vietnamese diacritics, so "nguyen" finds "Nguyễn". */
    static String fold(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd')
                .replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }
}
