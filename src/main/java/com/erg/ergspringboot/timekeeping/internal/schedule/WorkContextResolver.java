package com.erg.ergspringboot.timekeeping.internal.schedule;

import com.erg.ergspringboot.timekeeping.TimekeepingViews.SiteView;
import com.erg.ergspringboot.calendar.TeacherPeriod;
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
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScope;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The one place that answers "which school, shift, policy, sites and rules apply to this person on this day"
 * (shared by punches, my views, day aggregation and the admin API). There is no explicit person-to-shift model:
 * the company's shifts and policy (rows without a school) decide from the day they start, a school's own before that,
 * with at most one shift per weekday either way. The person's school, the sheet their punches are listed in, is their
 * first access scope that has timekeeping configured, else (company rule) their own or the root unit.
 */
@Component
public class WorkContextResolver {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter PERIOD = DateTimeFormatter.ofPattern("yyyy-MM");

    public static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant();
    }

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
    private final EducationUnitRepository units;

    WorkContextResolver(UserAccessScopeRepository scopes, UserRoleAssignmentRepository assignments, TkShiftRepository shifts, TkSiteRepository sites,
            TkRemoteRuleRepository remoteRules, TkPeriodLockRepository locks,
            TkRequestRepository requests, SaturdayModeResolver saturdays, SchoolSetupCache setups,
            TeacherPeriodReader periods, EducationUnitRepository units) {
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
        this.units = units;
    }

    private com.erg.ergspringboot.platform.security.EffectiveGrants effectiveGrants;

    /** Absent in focused unit tests: then only direct grants count. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEffectiveGrants(com.erg.ergspringboot.platform.security.EffectiveGrants effectiveGrants) {
        this.effectiveGrants = effectiveGrants;
    }

    /** Direct grants and those of the person's groups: a school reached through a group is a school of theirs too. */
    private List<UserRoleAssignment> activeGrants(String tenantId, Collection<String> userIds) {
        return effectiveGrants == null ? assignments.findActiveForUsers(tenantId, userIds, OffsetDateTime.now())
                : effectiveGrants.ofUsers(tenantId, userIds, OffsetDateTime.now());
    }

    /**
     * The school a person belongs to for timekeeping: the first of their schools (access scopes, then active
     * school-level role assignments, the model accounts are provisioned with today) that has a shift or a site.
     */
    public Optional<String> schoolOf(String tenantId, String userId) {
        return schoolOf(tenantId, userId, !companyShifts(tenantId).isEmpty());
    }

    /**
     * {@link #schoolOf} for a day: the fallbacks for people without a configured school exist only from the day the
     * company rule started, so an earlier day is rebuilt as before (no school, no row).
     */
    public Optional<String> schoolOf(String tenantId, String userId, LocalDate date) {
        return schoolOf(tenantId, userId, companyRuleOn(tenantId, date));
    }

    private Optional<String> schoolOf(String tenantId, String userId, boolean fallback) {
        // two queries on the person, then the cached setup of each candidate school: nothing tenant-wide is read
        Set<String> tried = new HashSet<>();
        List<UserAccessScope> own = scopes.findByUserIdInOrderByCreatedAtAsc(List.of(userId));
        for (UserAccessScope scope : own) {
            String school = scope.getEducationUnitId();
            if (school != null && tried.add(school) && setups.get(tenantId, school).configured()) return Optional.of(school);
        }
        List<UserRoleAssignment> roles = activeGrants(tenantId, List.of(userId));
        for (UserRoleAssignment assignment : roles) {
            String school = assignment.getScopeId();
            if (AccessScopeAssembler.isEducationUnitScopeType(assignment.getScopeType()) && school != null
                    && tried.add(school) && setups.get(tenantId, school).configured()) {
                return Optional.of(school);
            }
        }
        // teachers provisioned with a tenant-wide role only: the school they teach at in the timetable
        Optional<Map<String, String>> taught = teachingSchools(tenantId, List.of(userId),
                school -> setups.get(tenantId, school).configured());
        if (taught.isEmpty()) return Optional.empty(); // unknown is not "teaches nowhere": no fallback
        Map<String, String> found = taught.get();
        if (!found.containsKey(userId) && fallback) addFallbacks(tenantId, List.of(userId), own, roles, found);
        return Optional.ofNullable(found.get(userId));
    }

    /** Every school of the tenant with a shift or an active site of its own. */
    public Set<String> configuredSchools(String tenantId) {
        Set<String> configured = new HashSet<>();
        shifts.findByTenantId(tenantId).forEach(shift -> configured.add(shift.getSchoolId()));
        sites.findByTenantIdAndActiveTrue(tenantId).forEach(site -> configured.add(site.getSchoolId()));
        configured.remove(null); // company shifts
        return configured;
    }

    /**
     * {@link #schoolOf(String, String, LocalDate)} for many people in a few queries (daily close); people without a
     * school are left out.
     */
    public Map<String, String> schoolsOf(String tenantId, Collection<String> userIds, LocalDate date) {
        boolean fallback = companyRuleOn(tenantId, date);
        if (userIds.isEmpty()) return Map.of();
        Set<String> configured = configuredSchools(tenantId);
        Map<String, String> schools = new HashMap<>();
        List<UserAccessScope> own = scopes.findByUserIdInOrderByCreatedAtAsc(userIds);
        List<UserRoleAssignment> roles = activeGrants(tenantId, userIds);
        assignFirst(own, roles, configured, schools);
        List<String> missing = userIds.stream().filter(user -> !schools.containsKey(user)).distinct().toList();
        if (!missing.isEmpty()) {
            Optional<Map<String, String>> taught = teachingSchools(tenantId, missing, configured::contains);
            if (taught.isEmpty()) return schools; // those still missing get no fallback
            taught.get().forEach(schools::putIfAbsent);
        }
        if (fallback) addFallbacks(tenantId, userIds, own, roles, schools);
        return schools;
    }

    /** Each person's first school among {@code accepted}: by access scope, then by school-level role assignment. */
    private static void assignFirst(List<UserAccessScope> own, List<UserRoleAssignment> roles, Set<String> accepted,
            Map<String, String> schools) {
        for (UserAccessScope scope : own) {
            String unit = scope.getEducationUnitId();
            if (unit != null && accepted.contains(unit)) schools.putIfAbsent(scope.getUserId(), unit);
        }
        for (UserRoleAssignment assignment : roles) {
            String unit = assignment.getScopeId();
            if (unit != null && AccessScopeAssembler.isEducationUnitScopeType(assignment.getScopeType())
                    && accepted.contains(unit)) {
                schools.putIfAbsent(assignment.getUserId(), unit);
            }
        }
    }

    /**
     * The company rule covers people whose school has nothing configured; a punch and a day row still need a school to
     * be listed in: their first unit by access scope, then by role assignment, then the tenant's root unit.
     */
    private void addFallbacks(String tenantId, Collection<String> userIds, List<UserAccessScope> own,
            List<UserRoleAssignment> roles, Map<String, String> schools) {
        if (schools.keySet().containsAll(userIds)) return;
        List<EducationUnit> all = units.findByTenantIdOrderByNameAsc(tenantId);
        Set<String> ids = all.stream().map(EducationUnit::getId).collect(Collectors.toSet());
        assignFirst(own, roles, ids, schools);
        all.stream().filter(unit -> unit.getParentId() == null)
                .min(Comparator.comparing(EducationUnit::getCreatedAt).thenComparing(EducationUnit::getId))
                .ifPresent(root -> userIds.forEach(user -> schools.putIfAbsent(user, root.getId())));
    }

    /**
     * For people with no school-level scope: the configured school where they hold the most published periods in the
     * two months around today. A person who teaches nowhere is left out; empty when the calendar read failed.
     */
    private Optional<Map<String, String>> teachingSchools(String tenantId, Collection<String> userIds,
            Predicate<String> configured) {
        LocalDate today = LocalDate.now(ZONE);
        Map<String, String> result = new HashMap<>();
        var read = periods.readMany(tenantId, userIds, today.minusDays(31), today.plusDays(31));
        if (read.isEmpty()) return Optional.empty();
        read.get().forEach((user, list) -> list.stream().map(TeacherPeriod::schoolId)
                        .filter(school -> school != null && configured.test(school))
                        .collect(Collectors.groupingBy(school -> school, Collectors.counting()))
                        .entrySet().stream().max(Map.Entry.<String, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                        .ifPresent(best -> result.put(user, best.getKey())));
        return Optional.of(result);
    }

    public Optional<TkShift> shiftFor(String tenantId, String schoolId, LocalDate date) {
        return ShiftRules.shiftOn(shiftsOf(tenantId, schoolId), date);
    }

    /**
     * Every shift that can apply at the school, retired ones included: its own and the company's. Resolve a day's
     * shift with {@link ShiftRules#shiftOn}, which chooses between the two.
     */
    public List<TkShift> shiftsOf(String tenantId, String schoolId) {
        List<TkShift> all = new ArrayList<>(companyShifts(tenantId));
        setups.get(tenantId, schoolId).shifts().stream().map(SchoolSetup::toShift).forEach(all::add);
        return all;
    }

    private List<TkShift> companyShifts(String tenantId) {
        return setups.get(tenantId, SchoolSetupCache.COMPANY).shifts().stream().map(SchoolSetup::toShift).toList();
    }

    /** The company's and every school's shifts, for a view that is not about one school. */
    public List<TkShift> tenantShifts(String tenantId) {
        return shifts.findByTenantId(tenantId);
    }

    /** Whether the company decides {@code date}: from the creation day of its first shift on, switched off or not. */
    public boolean companyRuleOn(String tenantId, LocalDate date) {
        return ShiftRules.companyDecides(companyShifts(tenantId), date);
    }

    /**
     * The company policy in force on {@code date}, else the school's. Approval chains are per school: read those with
     * {@link #schoolPolicyFor}.
     */
    public TkPolicy policyFor(String tenantId, String schoolId, LocalDate date) {
        return inForce(tenantId, SchoolSetupCache.COMPANY, date)
                .orElseGet(() -> schoolPolicyFor(tenantId, schoolId, date));
    }

    /** The school's own policy; the column defaults (tolerance 5, block 15, ...) when nothing is configured. */
    public TkPolicy schoolPolicyFor(String tenantId, String schoolId, LocalDate date) {
        return inForce(tenantId, schoolId, date).orElseGet(() -> {
            TkPolicy defaults = new TkPolicy();
            defaults.setTenantId(tenantId);
            defaults.setSchoolId(schoolId);
            defaults.setEffectiveFrom(date);
            return defaults;
        });
    }

    private Optional<TkPolicy> inForce(String tenantId, String scope, LocalDate date) {
        return setups.get(tenantId, scope).policies().stream().filter(p -> !p.effectiveFrom().isAfter(date))
                .max(Comparator.comparing(SchoolSetup.PolicyCopy::effectiveFrom)).map(SchoolSetup::toPolicy);
    }

    /** Work units for a view: one decimal, two only for a quarter (a missing punch on a half-day shift). */
    public static BigDecimal units(BigDecimal value) {
        return value.setScale(Math.max(1, value.stripTrailingZeros().scale()));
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

    /** School id to name, for every unit of the tenant; "" when it has none, which {@code toMap} cannot hold as null. */
    public Map<String, String> schoolNames(String tenantId) {
        return units.findByTenantIdOrderByNameAsc(tenantId).stream()
                .collect(Collectors.toMap(EducationUnit::getId, u -> u.getName() == null ? "" : u.getName(), (a, b) -> a));
    }

    public static SiteView siteView(TkSite s) {
        return new SiteView(s.getId(), s.getName(), s.getLat().doubleValue(), s.getLng().doubleValue(), s.getRadiusM());
    }

    public static TimekeepingException periodLocked() {
        return new TimekeepingException(HttpStatus.CONFLICT, "PERIOD_LOCKED", "Kỳ công đã chốt");
    }
}
