package com.erg.ergspringboot.timekeeping.internal.request;

import com.erg.ergspringboot.timekeeping.DayPart;
import com.erg.ergspringboot.timekeeping.RequestStatus;
import com.erg.ergspringboot.timekeeping.internal.rules.LeaveDayCounter;
import com.erg.ergspringboot.timekeeping.internal.schedule.ShiftRules;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.HolidayPayMode;
import com.erg.ergspringboot.timekeeping.persistence.TkHoliday;
import com.erg.ergspringboot.timekeeping.persistence.TkHolidayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.users.persistence.EmployeeProfile;
import com.erg.ergspringboot.users.persistence.EmployeeProfileRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Annual leave: entitlement = policy {@code annual_leave_days} + one day per full {@code seniority_step_years},
 * the years counted whole from the join date ({@code EmployeeProfile.joinedAt}) to 31/12 of the year, so a join on
 * 01/08/2016 gives 14 for 2026. No join date: base days only; joined after that 31/12: 0 (no proration).
 * Used = APPROVED ANNUAL leave inside the year plus the holidays paid from annual leave that the balance covered (see
 * {@link #chargedAnnualHolidays}); a leave across year-end is recounted per year on its overlap
 * (school workdays, holidays). The policy is the one in force on 31/12 of the year; a holiday is covered under the
 * higher of that entitlement and the one in force on the holiday, so a later policy does not rewrite a past day.
 */
@Service
public class LeaveBalanceService {

    private final TkRequestRepository requests;
    private final TkHolidayRepository holidays;
    private final WorkContextResolver context;
    private final EmployeeProfileRepository profiles;

    LeaveBalanceService(TkRequestRepository requests, TkHolidayRepository holidays, WorkContextResolver context,
            EmployeeProfileRepository profiles) {
        this.requests = requests;
        this.holidays = holidays;
        this.context = context;
        this.profiles = profiles;
    }

    public BigDecimal annualBalance(String tenantId, String userId, int year) {
        return annualBalance(tenantId, userId, year, context.schoolOf(tenantId, userId).orElse(null));
    }

    /** As above for a caller that already resolved the person's school ({@code null}: none), so it is not looked up again. */
    public BigDecimal annualBalance(String tenantId, String userId, int year, String schoolId) {
        LocalDate joinedAt = joinedAt(tenantId, userId);
        BigDecimal requested = requestsUsed(tenantId, userId, year);
        BigDecimal held = charged(tenantId, userId, year, schoolId, joinedAt, requested).values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return entitlementOn(tenantId, schoolId, LocalDate.of(year, 12, 31), joinedAt, year).subtract(requested)
                .subtract(held);
    }

    private BigDecimal requestsUsed(String tenantId, String userId, int year) {
        LocalDate first = LocalDate.of(year, 1, 1);
        LocalDate last = LocalDate.of(year, 12, 31);
        return requests.findApprovedAnnualLeaveOverlapping(tenantId, userId, first, last).stream()
                .map(r -> daysInside(r, first, last))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Days off paid from annual leave (pay mode ANNUAL_LEAVE) on which the person has a shift, taken out of the
     * balance in date order while at least one day is left; a day the balance no longer covers becomes unpaid (KL).
     */
    public Set<LocalDate> chargedAnnualHolidays(String tenantId, String userId, int year) {
        return charged(tenantId, userId, year, context.schoolOf(tenantId, userId).orElse(null), joinedAt(tenantId, userId),
                requestsUsed(tenantId, userId, year)).keySet();
    }

    /** The charged holidays with what each takes out: the shift's units for a company shift, 1 for a school shift. */
    private Map<LocalDate, BigDecimal> charged(String tenantId, String userId, int year, String school,
            LocalDate joinedAt, BigDecimal requested) {
        if (school == null) return Map.of();
        List<TkShift> shifts = context.shiftsOf(tenantId, school);
        BigDecimal atYearEnd = entitlementOn(tenantId, school, LocalDate.of(year, 12, 31), joinedAt, year);
        Map<LocalDate, BigDecimal> charged = new HashMap<>();
        holidays.findForSchool(tenantId, school, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .filter(h -> h.getPayMode() == HolidayPayMode.ANNUAL_LEAVE)
                .map(TkHoliday::getHolidayDate).distinct().sorted()
                .forEach(d -> ShiftRules.shiftOn(shifts, d).ifPresent(shift -> {
                    BigDecimal units = ShiftRules.leaveUnits(shift);
                    BigDecimal used = charged.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                    // the higher one: a later raise must not un-charge a past holiday through the leave it allowed
                    BigDecimal left = entitlementOn(tenantId, school, d, joinedAt, year).max(atYearEnd).subtract(requested);
                    if (left.subtract(used).compareTo(units) >= 0) charged.put(d, units);
                }));
        return charged;
    }

    /**
     * The balance once other PENDING annual leave is also taken out, so two pending requests cannot overdraw it.
     * {@code excludeRequestId} (nullable) is the request being checked.
     */
    public BigDecimal availableAnnual(String tenantId, String userId, int year, String excludeRequestId) {
        LocalDate first = LocalDate.of(year, 1, 1);
        LocalDate last = LocalDate.of(year, 12, 31);
        BigDecimal pending = requests.findAnnualLeaveOverlapping(tenantId, userId, RequestStatus.PENDING, first, last)
                .stream().filter(r -> !r.getId().equals(excludeRequestId))
                .map(r -> daysInside(r, first, last))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return annualBalance(tenantId, userId, year).subtract(pending);
    }

    /**
     * Leave days in {@code from..to} at the school: days with a shift in effect, minus holidays (half for AM/PM). A day
     * on a company shift counts its work units (a Saturday worth 0.5 is half a day).
     */
    public BigDecimal countDays(String tenantId, String schoolId, LocalDate from, LocalDate to, DayPart part) {
        List<TkShift> shifts = context.shiftsOf(tenantId, schoolId);
        Set<LocalDate> offDays = holidays.findForSchool(tenantId, schoolId, from, to).stream()
                .map(TkHoliday::getHolidayDate).collect(Collectors.toCollection(HashSet::new));
        offDays.addAll(context.saturdayOffDays(tenantId, from, to));
        return from.datesUntil(to.plusDays(1))
                .flatMap(d -> ShiftRules.shiftOn(shifts, d).stream()
                        .map(shift -> LeaveDayCounter.count(d, d, part, EnumSet.allOf(DayOfWeek.class), offDays)
                                .multiply(ShiftRules.leaveUnits(shift))))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal entitlement(String tenantId, String userId, int year) {
        return entitlementOn(tenantId, context.schoolOf(tenantId, userId).orElse(null), LocalDate.of(year, 12, 31),
                joinedAt(tenantId, userId), year);
    }

    private LocalDate joinedAt(String tenantId, String userId) {
        return profiles.findByUserIdAndTenantId(userId, tenantId).map(EmployeeProfile::getJoinedAt).orElse(null);
    }

    /** The year's entitlement under the policy in force on {@code date}. */
    private BigDecimal entitlementOn(String tenantId, String schoolId, LocalDate date, LocalDate joinedAt, int year) {
        TkPolicy policy = context.policyFor(tenantId, schoolId == null ? "" : schoolId, date);
        return BigDecimal.valueOf(entitlement(policy.getAnnualLeaveDays(), policy.getSeniorityStepYears(), joinedAt, year));
    }

    static int entitlement(int baseDays, int stepYears, LocalDate joinedAt, int year) {
        LocalDate yearEnd = LocalDate.of(year, 12, 31);
        if (joinedAt == null) return baseDays;
        if (joinedAt.isAfter(yearEnd)) return 0;
        int completedYears = Period.between(joinedAt, yearEnd).getYears();
        return baseDays + (stepYears > 0 ? completedYears / stepYears : 0);
    }

    private BigDecimal daysInside(TkRequest leave, LocalDate first, LocalDate last) {
        if (!leave.getFromDate().isBefore(first) && !leave.getToDate().isAfter(last) && leave.getDays() != null) {
            return leave.getDays();
        }
        LocalDate from = leave.getFromDate().isBefore(first) ? first : leave.getFromDate();
        LocalDate to = leave.getToDate().isAfter(last) ? last : leave.getToDate();
        DayPart part = from.equals(to) ? leave.getPart() : DayPart.FULL;
        return countDays(leave.getTenantId(), leave.getSchoolId(), from, to, part);
    }
}
