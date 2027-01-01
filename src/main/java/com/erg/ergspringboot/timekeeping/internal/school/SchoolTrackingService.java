package com.erg.ergspringboot.timekeeping.internal.school;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolInState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolOutState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRow;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignmentRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** The admin's daily tracking of the punches at the school: other callers and rights than the punch itself. */
@Service
public class SchoolTrackingService {

    private final TkSchoolAssignmentRepository assignments;
    private final TkSchoolPunchRepository punches;
    private final SchoolDays schoolDays;
    private final TeacherPeriodReader timetable;
    private final WorkContextResolver context;
    private final UserRepository users;
    private final Clock clock;

    SchoolTrackingService(TkSchoolAssignmentRepository assignments, TkSchoolPunchRepository punches,
            SchoolDays schoolDays, TeacherPeriodReader timetable, WorkContextResolver context, UserRepository users,
            Clock clock) {
        this.assignments = assignments;
        this.punches = punches;
        this.schoolDays = schoolDays;
        this.timetable = timetable;
        this.context = context;
        this.users = users;
        this.clock = clock;
    }

    /**
     * One row per person and school of the day; a punched row is kept whatever the timetable says now. A school with no
     * active site cannot be punched at, so an unpunched side there has no state.
     */
    public List<SchoolPunchRow> tracking(String tenantId, SchoolScope scope, LocalDate date, String schoolId) {
        if (schoolId != null) scope.require(schoolId);
        Instant now = clock.instant();
        List<TkSchoolAssignment> rows = assignments
                .findByTenantIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(tenantId, date, date).stream()
                .filter(a -> shown(scope, schoolId, a.getSchoolId())).toList();
        List<TkSchoolPunch> done = punches.findByTenantIdAndWorkDate(tenantId, date).stream()
                .filter(p -> shown(scope, schoolId, p.getSchoolId())).toList();
        List<SchoolDay> days = rows.isEmpty() ? List.of()
                : schoolDays.on(tenantId, date, rows, published(tenantId, date, schoolId));
        Map<PersonSchool, SchoolDay> byKey = days.stream().collect(Collectors.toMap(
                d -> new PersonSchool(d.assignment().getUserId(), d.assignment().getSchoolId()), d -> d));
        Set<PersonSchool> keys = new LinkedHashSet<>(byKey.keySet());
        done.forEach(p -> keys.add(new PersonSchool(p.getUserId(), p.getSchoolId())));
        if (keys.isEmpty()) return List.of();
        Map<String, String> people = users
                .findByTenantIdAndIdInAnyStatus(tenantId, keys.stream().map(PersonSchool::userId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getFullName() == null ? "" : u.getFullName(), (a, b) -> a));
        Map<String, String> schools = context.schoolNames(tenantId);
        // the reminder job's own check: nothing is asked of whoever it would not remind, punches made still show
        Set<String> punching = Set.copyOf(users.findActiveUserIdsHoldingPermission(tenantId,
                DayAggregationService.SELF_PERMISSION, date));
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi"));
        return keys.stream().map(k -> row(k, date, byKey.get(k), done, people.get(k.userId()),
                        schools.get(k.schoolId()),
                        !punching.contains(k.userId()) || context.activeSites(tenantId, k.schoolId()).isEmpty(), now))
                .filter(Objects::nonNull)
                .filter(r -> r.inAt() != null || r.outAt() != null || punching.contains(r.userId()))
                .sorted(Comparator.comparing(SchoolPunchRow::schoolName, Comparator.nullsLast(vietnamese))
                        .thenComparing(SchoolPunchRow::name, Comparator.nullsLast(vietnamese)))
                .toList();
    }

    private static boolean shown(SchoolScope scope, String wanted, String schoolId) {
        return wanted == null ? scope.allows(schoolId) : wanted.equals(schoolId);
    }

    private static SchoolPunchRow row(PersonSchool key, LocalDate date, SchoolDay day, List<TkSchoolPunch> done, String name,
            String schoolName, boolean asksNothing, Instant now) {
        List<TkSchoolPunch> own = done.stream().filter(p -> p.getUserId().equals(key.userId())).toList();
        TkSchoolPunch in = SchoolPunchService.find(own, key.schoolId(), IN).orElse(null);
        TkSchoolPunch out = SchoolPunchService.find(own, key.schoolId(), OUT).orElse(null);
        TkSchoolPunch punched = out != null ? out : in;
        boolean onLeave = day != null && day.onLeave();
        // a day on leave still needs the assignment to cover it: a stopped one gives no row
        if (punched == null && !day.covers(IN) && !day.covers(OUT)) return null;
        SchoolInState inState = null;
        SchoolOutState outState = null;
        if (!onLeave) {
            if (in != null) {
                inState = in.getLateMinutes() > 0 ? SchoolInState.LATE : SchoolInState.ON_TIME;
            } else if (day != null && day.requires(IN) && !asksNothing) {
                inState = now.isBefore(day.opens(IN)) ? SchoolInState.NOT_OPEN
                        : now.isAfter(day.closes(IN)) ? SchoolInState.MISSING : SchoolInState.PENDING;
            }
            if (out != null) {
                outState = SchoolOutState.DONE;
            } else if (day != null && day.requires(OUT) && !asksNothing) {
                outState = now.isBefore(day.opens(OUT)) ? SchoolOutState.NOT_OPEN
                        : now.isAfter(day.closes(OUT)) ? SchoolOutState.MISSING : SchoolOutState.PENDING;
            }
        }
        return new SchoolPunchRow(date, key.userId(), name, key.schoolId(), schoolName,
                punched != null ? punched.getFirstStart() : day.start(),
                // the end the OUT state is counted from; a made OUT, or a period gone from the timetable, keeps its own
                out != null || day == null ? punched.getLastEnd() : day.end(),
                in == null ? null : in.getServerTime(), out == null ? null : out.getServerTime(),
                in == null ? 0 : in.getLateMinutes(), inState, outState, onLeave);
    }

    private List<TeachingPeriod> published(String tenantId, LocalDate date, String schoolId) {
        return timetable.published(tenantId, date, date, schoolId, null)
                .orElseThrow(TeacherPeriodReader::scheduleUnavailable);
    }
}
