package com.erg.ergspringboot.timekeeping.internal.school;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolInState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolOutState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRow;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignmentRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The admin's daily tracking of the punches at the school: other callers and rights than the punch itself. */
@Service
public class SchoolTrackingService {

    /** A person at a school. */
    private record Key(String userId, String schoolId) {}

    private final TkSchoolAssignmentRepository assignments;
    private final TkSchoolPunchRepository punches;
    private final SchoolDays schoolDays;
    private final TeacherPeriodReader timetable;
    private final WorkContextResolver context;
    private final UserRepository users;
    private final EducationUnitRepository units;
    private final Clock clock;

    SchoolTrackingService(TkSchoolAssignmentRepository assignments, TkSchoolPunchRepository punches,
            SchoolDays schoolDays, TeacherPeriodReader timetable, WorkContextResolver context, UserRepository users,
            EducationUnitRepository units, Clock clock) {
        this.assignments = assignments;
        this.punches = punches;
        this.schoolDays = schoolDays;
        this.timetable = timetable;
        this.context = context;
        this.users = users;
        this.units = units;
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
        Map<Key, SchoolDay> byKey = days.stream().collect(Collectors.toMap(
                d -> new Key(d.assignment().getUserId(), d.assignment().getSchoolId()), d -> d));
        Set<Key> keys = new LinkedHashSet<>(byKey.keySet());
        done.forEach(p -> keys.add(new Key(p.getUserId(), p.getSchoolId())));
        if (keys.isEmpty()) return List.of();
        Map<String, String> people = users
                .findByTenantIdAndIdInAnyStatus(tenantId, keys.stream().map(Key::userId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getFullName(), (a, b) -> a));
        Map<String, String> schools = schoolNames(tenantId);
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi"));
        return keys.stream().map(k -> row(k, date, byKey.get(k), done, people.get(k.userId()),
                        schools.get(k.schoolId()), context.activeSites(tenantId, k.schoolId()).isEmpty(), now))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(SchoolPunchRow::schoolName, Comparator.nullsLast(vietnamese))
                        .thenComparing(SchoolPunchRow::name, Comparator.nullsLast(vietnamese)))
                .toList();
    }

    private static boolean shown(SchoolScope scope, String wanted, String schoolId) {
        return wanted == null ? scope.allows(schoolId) : wanted.equals(schoolId);
    }

    private static SchoolPunchRow row(Key key, LocalDate date, SchoolDay day, List<TkSchoolPunch> done, String name,
            String schoolName, boolean noSite, Instant now) {
        List<TkSchoolPunch> own = done.stream().filter(p -> p.getUserId().equals(key.userId())).toList();
        TkSchoolPunch in = SchoolPunchService.find(own, key.schoolId(), IN).orElse(null);
        TkSchoolPunch out = SchoolPunchService.find(own, key.schoolId(), OUT).orElse(null);
        TkSchoolPunch punched = out != null ? out : in;
        boolean onLeave = day != null && day.onLeave();
        if (punched == null && !onLeave && !day.requires(IN) && !day.requires(OUT)) return null;
        SchoolInState inState = null;
        SchoolOutState outState = null;
        if (!onLeave) {
            if (in != null) {
                inState = in.getLateMinutes() > 0 ? SchoolInState.LATE : SchoolInState.ON_TIME;
            } else if (day != null && day.requires(IN) && !noSite) {
                inState = now.isBefore(day.opens(IN)) ? SchoolInState.NOT_OPEN
                        : now.isAfter(day.closes(IN)) ? SchoolInState.MISSING : SchoolInState.PENDING;
            }
            if (out != null) {
                outState = SchoolOutState.DONE;
            } else if (day != null && day.requires(OUT) && !noSite) {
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
                .orElseThrow(() -> new TimekeepingException(HttpStatus.SERVICE_UNAVAILABLE, "SCHEDULE_UNAVAILABLE",
                        "Không đọc được lịch dạy, thử lại sau"));
    }

    private Map<String, String> schoolNames(String tenantId) {
        return units.findByTenantIdOrderByNameAsc(tenantId).stream()
                .collect(Collectors.toMap(EducationUnit::getId, EducationUnit::getName, (a, b) -> a, LinkedHashMap::new));
    }
}
