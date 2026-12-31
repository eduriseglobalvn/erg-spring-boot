package com.erg.ergspringboot.timekeeping.internal.school;

import com.erg.ergspringboot.timekeeping.internal.request.AffectedPeriodsService;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.DayPart;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicyRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Which assignments ask for a punch on a day: the published periods, less holidays and approved leave. */
@Component
class SchoolDays {

    private final PunchReminders reminders;
    private final TkRequestRepository requests;

    private final TkPolicyRepository policies;

    SchoolDays(PunchReminders reminders, TkRequestRepository requests, TkPolicyRepository policies) {
        this.reminders = reminders;
        this.requests = requests;
        this.policies = policies;
    }

    /** The company row in force on that date (not today's), so a later change leaves past days as they were. */
    SchoolDay.Times times(String tenantId, LocalDate date) {
        return SchoolDay.Times.of(policies
                .findFirstByTenantIdAndSchoolIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(tenantId, null, date)
                .orElseGet(TkPolicy::new));
    }

    /** At most one per person and school; {@code periods} may hold more people, schools and days than asked for. */
    List<SchoolDay> on(String tenantId, LocalDate date, List<TkSchoolAssignment> assignments,
            List<TeachingPeriod> periods) {
        if (assignments.isEmpty()) return List.of();
        Set<String> people = assignments.stream().map(TkSchoolAssignment::getUserId).collect(Collectors.toSet());
        List<TkRequest> approved = people.size() == 1
                ? requests.findApprovedOnForUser(tenantId, people.iterator().next(), date)
                : requests.findApprovedOn(tenantId, date);
        Map<String, List<TkRequest>> leave = approved.stream()
                .filter(r -> r.getType() == RequestType.LEAVE || r.getType() == RequestType.BUSINESS)
                .collect(Collectors.groupingBy(TkRequest::getUserId));
        SchoolDay.Times times = times(tenantId, date);
        Map<String, Boolean> holiday = new HashMap<>();
        Map<String, SchoolDay> days = new LinkedHashMap<>();
        for (TkSchoolAssignment a : assignments) {
            List<TeachingPeriod> assigned = new ArrayList<>();
            for (TeachingPeriod p : periods) {
                if (p.teacherUserId().equals(a.getUserId()) && p.schoolId().equals(a.getSchoolId())
                        && LocalDate.ofInstant(p.start(), WorkContextResolver.ZONE).equals(date)
                        && a.getSlots().stream().anyMatch(s -> SlotTimetable.matches(s, p))) {
                    assigned.add(p);
                }
            }
            if (assigned.isEmpty()
                    || holiday.computeIfAbsent(a.getSchoolId(), s -> reminders.holiday(tenantId, s, date))) {
                continue;
            }
            List<TkRequest> away = leave.getOrDefault(a.getUserId(), List.of());
            List<TeachingPeriod> left = assigned.stream()
                    .filter(p -> away.stream().noneMatch(r -> covers(r.getPart(), p))).toList();
            List<TeachingPeriod> counted = left.isEmpty() ? assigned : left;
            Instant start = counted.stream().map(TeachingPeriod::start).min(Comparator.naturalOrder()).orElseThrow();
            Instant end = counted.stream().map(TeachingPeriod::end).max(Comparator.naturalOrder()).orElseThrow();
            // stopped and assigned again on one day: one row, from the assignment that still asks for something
            days.merge(a.getUserId() + "|" + a.getSchoolId(), new SchoolDay(a, date, start, end, left.isEmpty(), times),
                    BinaryOperator.maxBy(Comparator
                            .comparing((SchoolDay d) -> d.requires(PunchDirection.IN) || d.requires(PunchDirection.OUT))
                            .thenComparing(d -> d.assignment().getStoppedAt() == null)));
        }
        return List.copyOf(days.values());
    }

    private static boolean covers(DayPart part, TeachingPeriod p) {
        return part == DayPart.FULL || (part == DayPart.AM) == AffectedPeriodsService.morning(p.start());
    }
}
