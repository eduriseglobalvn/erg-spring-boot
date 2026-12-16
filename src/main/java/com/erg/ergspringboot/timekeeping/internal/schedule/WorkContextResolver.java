package com.erg.ergspringboot.timekeeping.internal.schedule;

import com.erg.ergspringboot.timekeeping.SaturdayMode;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.persistence.TkPeriodLockRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkRemoteRule;
import com.erg.ergspringboot.timekeeping.persistence.TkRemoteRuleRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import com.erg.ergspringboot.platform.security.AccessScopeAssembler;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScope;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The one place that answers "which school, shift, policy, sites and rules apply to this person on this day"
 * (shared by punches, my views, day aggregation and the admin API). There is no explicit person-to-shift model:
 * a school has at most one shift per weekday, and the person's school is their first access scope that has
 * timekeeping configured.
 */
@Component
public class WorkContextResolver {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter PERIOD = DateTimeFormatter.ofPattern("yyyy-MM");

    private final UserAccessScopeRepository scopes;
    private final UserRoleAssignmentRepository assignments;
    private final TkShiftRepository shifts;
    private final TkSiteRepository sites;
    private final TkRemoteRuleRepository remoteRules;
    private final TkPeriodLockRepository locks;
    private final TkRequestRepository requests;
    private final SaturdayModeResolver saturdays;
    private final SchoolSetupCache setups;
    private final TeacherPeriodReader periods;

    WorkContextResolver(UserAccessScopeRepository scopes, UserRoleAssignmentRepository assignments, TkShiftRepository shifts, TkSiteRepository sites,
            TkRemoteRuleRepository remoteRules, TkPeriodLockRepository locks,
            TkRequestRepository requests, SaturdayModeResolver saturdays, SchoolSetupCache setups,
            TeacherPeriodReader periods) {
        this.scopes = scopes;
        this.assignments = assignments;
        this.shifts = shifts;
        this.sites = sites;
        this.remoteRules = remoteRules;
        this.locks = locks;
        this.requests = requests;
        this.saturdays = saturdays;
        this.setups = setups;
        this.periods = periods;
    }

    /**
     * The school a person belongs to for timekeeping: the first of their schools (access scopes, then active
     * school-level role assignments, the model accounts are provisioned with today) that has a shift or a site.
     */
    public Optional<String> schoolOf(String tenantId, String userId) {
        // two queries on the person, then the cached setup of each candidate school: nothing tenant-wide is read
        Set<String> tried = new HashSet<>();
        for (UserAccessScope scope : scopes.findByUserIdInOrderByCreatedAtAsc(List.of(userId))) {
            String school = scope.getEducationUnitId();
            if (school != null && tried.add(school) && setups.get(tenantId, school).configured()) return Optional.of(school);
        }
        for (UserRoleAssignment assignment : assignments.findActiveForUsers(tenantId, List.of(userId), OffsetDateTime.now())) {
            String school = assignment.getScopeId();
            if (AccessScopeAssembler.isEducationUnitScopeType(assignment.getScopeType()) && school != null
                    && tried.add(school) && setups.get(tenantId, school).configured()) {
                return Optional.of(school);
            }
        }
        // teachers provisioned with a tenant-wide role only: the school they teach at in the timetable
        return Optional.ofNullable(teachingSchools(tenantId, List.of(userId),
                school -> setups.get(tenantId, school).configured()).get(userId));
    }

    /** {@link #schoolOf} for many people in a few queries (daily close); people without a school are left out. */
    public Map<String, String> schoolsOf(String tenantId, Collection<String> userIds) {
        if (userIds.isEmpty()) return Map.of();
        Set<String> configured = new HashSet<>();
        shifts.findByTenantId(tenantId).forEach(shift -> configured.add(shift.getSchoolId()));
        sites.findByTenantIdAndActiveTrue(tenantId).forEach(site -> configured.add(site.getSchoolId()));
        Map<String, String> schools = new HashMap<>();
        for (UserAccessScope scope : scopes.findByUserIdInOrderByCreatedAtAsc(userIds)) {
            if (configured.contains(scope.getEducationUnitId())) {
                schools.putIfAbsent(scope.getUserId(), scope.getEducationUnitId());
            }
        }
        for (UserRoleAssignment assignment : assignments.findActiveForUsers(tenantId, userIds, OffsetDateTime.now())) {
            if (AccessScopeAssembler.isEducationUnitScopeType(assignment.getScopeType())
                    && configured.contains(assignment.getScopeId())) {
                schools.putIfAbsent(assignment.getUserId(), assignment.getScopeId());
            }
        }
        List<String> missing = userIds.stream().filter(user -> !schools.containsKey(user)).distinct().toList();
        if (!missing.isEmpty()) teachingSchools(tenantId, missing, configured::contains).forEach(schools::putIfAbsent);
        return schools;
    }

    /**
     * For people with no school-level scope: the configured school where they hold the most published periods in the
     * two months around today. Empty for a person who teaches nowhere, or when the calendar read failed.
     */
    private Map<String, String> teachingSchools(String tenantId, Collection<String> userIds,
            java.util.function.Predicate<String> configured) {
        LocalDate today = LocalDate.now(ZONE);
        Map<String, String> result = new HashMap<>();
        periods.readMany(tenantId, userIds, today.minusDays(31), today.plusDays(31)).orElse(Map.of())
                .forEach((user, list) -> list.stream().map(com.erg.ergspringboot.calendar.TeacherPeriod::schoolId)
                        .filter(school -> school != null && configured.test(school))
                        .collect(java.util.stream.Collectors.groupingBy(school -> school, java.util.stream.Collectors.counting()))
                        .entrySet().stream().max(Map.Entry.<String, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                        .ifPresent(best -> result.put(user, best.getKey())));
        return result;
    }

    public Optional<TkShift> shiftFor(String tenantId, String schoolId, LocalDate date) {
        return shiftOn(shiftsOf(tenantId, schoolId), date);
    }

    /** Every shift of the school, retired ones included: resolve a day's shift with {@link #shiftOn}. */
    public List<TkShift> shiftsOf(String tenantId, String schoolId) {
        return setups.get(tenantId, schoolId).shifts().stream().map(SchoolSetup::toShift).toList();
    }

    /**
     * The school's shift in effect on {@code date}, from a list loaded with {@link #shiftsOf}: it runs on the date's
     * ISO weekday, was created on or before the date and was not deactivated on or before it (Vietnam dates). So a
     * retired shift still rebuilds its past days, and stops applying from its deactivation day.
     */
    public static Optional<TkShift> shiftOn(List<TkShift> schoolShifts, LocalDate date) {
        int weekday = date.getDayOfWeek().getValue();
        return schoolShifts.stream().filter(shift -> inEffect(shift, date)
                && Arrays.asList(shift.getWeekdays()).contains(weekday)).findFirst();
    }

    /**
     * The shift that sets the month's standard workload (công chuẩn) on {@code date}: as {@link #shiftOn}, but a shift
     * created during a month already counts from that month's 1st, so the first month is not cut short.
     */
    public static Optional<TkShift> standardShiftOn(List<TkShift> schoolShifts, LocalDate date) {
        int weekday = date.getDayOfWeek().getValue();
        LocalDate monthEnd = date.withDayOfMonth(date.lengthOfMonth());
        return schoolShifts.stream().filter(shift -> inEffect(shift, date, monthEnd)
                && Arrays.asList(shift.getWeekdays()).contains(weekday)).findFirst();
    }

    static boolean inEffect(TkShift shift, LocalDate date) {
        return inEffect(shift, date, date);
    }

    private static boolean inEffect(TkShift shift, LocalDate date, LocalDate createdBy) {
        boolean started = shift.getCreatedAt() == null
                || !shift.getCreatedAt().atZoneSameInstant(ZONE).toLocalDate().isAfter(createdBy);
        boolean retired = shift.getDeactivatedAt() != null
                && !date.isBefore(LocalDate.ofInstant(shift.getDeactivatedAt(), ZONE));
        return started && !retired;
    }

    /** Falls back to the column defaults (tolerance 5, block 15, face required, ...) when nothing is configured. */
    public TkPolicy policyFor(String tenantId, String schoolId, LocalDate date) {
        return setups.get(tenantId, schoolId).policies().stream().filter(p -> !p.effectiveFrom().isAfter(date))
                .max(Comparator.comparing(SchoolSetup.PolicyCopy::effectiveFrom)).map(SchoolSetup::toPolicy).orElseGet(() -> {
                    TkPolicy defaults = new TkPolicy();
                    defaults.setTenantId(tenantId);
                    defaults.setSchoolId(schoolId);
                    defaults.setEffectiveFrom(date);
                    return defaults;
                });
    }

    public List<TkSite> activeSites(String tenantId, String schoolId) {
        return setups.get(tenantId, schoolId).sites().stream().map(SchoolSetup::toSite).toList();
    }

    /**
     * Remote when the person has an approved WFH request covering the day, the day is a Saturday set to WFH, or a rule
     * names the person or weekday. A Saturday mode is the more specific choice, so it is read before the weekly rules.
     */
    public boolean isRemote(String tenantId, String schoolId, String userId, LocalDate date, String shiftId) {
        if (requests.hasApprovedWfh(tenantId, userId, date)) return true;
        if (saturdays.modeOn(tenantId, date).filter(mode -> mode == SaturdayMode.WFH).isPresent()
                && SaturdayModeResolver.appliesTo(shiftFor(tenantId, schoolId, date).orElse(null), userId)) {
            return true;
        }
        int weekday = date.getDayOfWeek().getValue();
        for (TkRemoteRule rule : remoteRules.findByTenantIdAndSchoolIdAndActiveTrue(tenantId, schoolId)) {
            if (rule.getShiftId() != null && !rule.getShiftId().equals(shiftId)) continue;
            boolean applies = switch (rule.getKind()) {
                case USERS -> rule.getUserIds() != null && rule.getUserIds().contains(userId);
                case WEEKDAY -> rule.getWeekday() != null && rule.getWeekday() == weekday;
                case APPROVED_WFH -> false; // checked above for everyone; the rule kind is kept for old rows
            };
            if (applies) return true;
        }
        return false;
    }

    /** Saturdays in the range set to a paid or unpaid day off; not working days for leave counting. */
    public Set<LocalDate> saturdayOffDays(String tenantId, LocalDate from, LocalDate to) {
        return saturdays.offDays(tenantId, from, to);
    }

    public boolean isLocked(String tenantId, String schoolId, LocalDate date) {
        return locks.existsByTenantIdAndSchoolIdAndPeriodAndReopenedAtIsNull(tenantId, schoolId, date.format(PERIOD));
    }

    /** Guard for every write into a period: punches, requests, admin edits. */
    public void requireOpen(String tenantId, String schoolId, LocalDate date) {
        if (isLocked(tenantId, schoolId, date)) throw periodLocked();
    }

    public static TimekeepingException periodLocked() {
        return new TimekeepingException(HttpStatus.CONFLICT, "PERIOD_LOCKED", "Kỳ công đã chốt");
    }
}
