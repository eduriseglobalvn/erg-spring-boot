package com.erg.ergspringboot.timekeeping.internal.school;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignmentRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reminds of a missing punch at the school: IN at the configured time before the first period, OUT (only after an IN)
 * when the last period ends. The outbox key keeps it to one message per person, school, day and side. The daily
 * reminder job is separate.
 */
@Component
public class SchoolPunchReminderJob {

    static final String JOB_NAME = "timekeeping-school-punch-reminder";
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Logger log = LoggerFactory.getLogger(SchoolPunchReminderJob.class);

    private final TkSchoolAssignmentRepository assignments;
    private final TkSchoolPunchRepository punches;
    private final SchoolDays schoolDays;
    private final TeacherPeriodReader timetable;
    private final WorkContextResolver context;
    private final UserRepository users;
    private final NotificationAdminOperations notifications;
    private final ClusterJobLock jobLock;
    private final Clock clock;

    SchoolPunchReminderJob(TkSchoolAssignmentRepository assignments, TkSchoolPunchRepository punches,
            SchoolDays schoolDays, TeacherPeriodReader timetable, WorkContextResolver context, UserRepository users,
            NotificationAdminOperations notifications, ClusterJobLock jobLock,
            Clock clock) {
        this.assignments = assignments;
        this.punches = punches;
        this.schoolDays = schoolDays;
        this.timetable = timetable;
        this.context = context;
        this.users = users;
        this.notifications = notifications;
        this.jobLock = jobLock;
        this.clock = clock;
    }

    @Scheduled(cron = "${erg.timekeeping.reminder-cron:0 */5 * * * *}", zone = "Asia/Ho_Chi_Minh")
    public void run() {
        jobLock.callExclusively(JOB_NAME, this::remindDue);
    }

    /** Returns how many reminders were handed to the outbox (repeats are absorbed there). */
    public int remindDue() {
        Instant now = clock.instant();
        LocalDate date = LocalDate.ofInstant(now, WorkContextResolver.ZONE);
        List<String> tenants;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            tenants = assignments.findTenantIdsRunningOn(date);
        }
        int sent = 0;
        for (String tenantId : tenants) {
            try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
                sent += remindTenant(tenantId, date, now);
            } catch (RuntimeException ex) {
                log.warn("School punch reminders failed for tenant {}: {}", tenantId, ex.getClass().getSimpleName());
            }
        }
        return sent;
    }

    private int remindTenant(String tenantId, LocalDate date, Instant now) {
        List<TkSchoolAssignment> running = assignments
                .findByTenantIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(tenantId, date, date).stream()
                .filter(a -> a.getStoppedAt() == null).toList();
        // nights and days without a slot: stop before reading the timetable
        if (running.isEmpty()) return 0;
        int opensBefore = schoolDays.times(tenantId, date).inOpensBefore();
        List<TkSchoolAssignment> near = running.stream().filter(a -> mayBeOpen(a, date, now, opensBefore)).toList();
        if (near.isEmpty()) return 0;
        Set<String> punching = Set.copyOf(users.findActiveUserIdsHoldingPermission(tenantId,
                DayAggregationService.SELF_PERMISSION, date));
        List<TkSchoolAssignment> asked = running.stream().filter(a -> punching.contains(a.getUserId())).toList();
        if (near.stream().noneMatch(a -> punching.contains(a.getUserId()))) return 0;
        List<TeachingPeriod> periods = timetable.published(tenantId, date, date, null, null).orElse(List.of());
        List<TkSchoolPunch> done = punches.findByTenantIdAndWorkDate(tenantId, date);
        Map<String, String> schools = context.schoolNames(tenantId);
        int sent = 0;
        for (SchoolDay day : schoolDays.on(tenantId, date, asked, periods)) {
            String userId = day.assignment().getUserId();
            String schoolId = day.assignment().getSchoolId();
            Set<PunchDirection> punched = done.stream()
                    .filter(p -> p.getUserId().equals(userId) && p.getSchoolId().equals(schoolId))
                    .map(TkSchoolPunch::getDirection).collect(Collectors.toSet());
            PunchDirection due = day.due(punched.contains(PunchDirection.IN), punched.contains(PunchDirection.OUT), now)
                    .orElse(null);
            if (due == null || context.activeSites(tenantId, schoolId).isEmpty()
                    || context.isLocked(tenantId, schoolId, date)) {
                continue;
            }
            if (send(tenantId, day, due, schools.get(schoolId))) sent++;
        }
        return sent;
    }

    /**
     * A slot of today whose stored start is no more than the IN opening plus two hours ahead (the slack covers a period moved
     * within its slot since it was picked).
     */
    private static boolean mayBeOpen(TkSchoolAssignment a, LocalDate date, Instant now, int opensBefore) {
        int minute = LocalTime.ofInstant(now, WorkContextResolver.ZONE).toSecondOfDay() / 60;
        int lead = opensBefore + 120;
        return a.getSlots().stream().anyMatch(s -> s.weekday() == date.getDayOfWeek().getValue()
                && LocalTime.parse(s.start()).toSecondOfDay() / 60 - lead <= minute);
    }

    private boolean send(String tenantId, SchoolDay day, PunchDirection direction, String school) {
        boolean in = direction == PunchDirection.IN;
        String userId = day.assignment().getUserId();
        String at = (in ? day.start() : day.end()).atZone(WorkContextResolver.ZONE).format(HH_MM);
        try {
            notifications.send(tenantId, "system", new AdminSendRequest(
                    (in ? "tk-school-in:" : "tk-school-out:") + userId + ":" + day.assignment().getSchoolId() + ":"
                            + day.date(),
                    in ? "TIMEKEEPING_PUNCH_REMINDER" : "TIMEKEEPING_PUNCH_OUT_REMINDER",
                    "timekeeping_school_assignment",
                    day.assignment().getId(),
                    in ? "Bạn chưa chấm vào tại trường" : "Bạn chưa chấm ra tại trường",
                    school + (in ? ": tiết đầu bắt đầu lúc " : ": tiết cuối kết thúc lúc ") + at
                            + ". Bấm để chấm công.",
                    "/teacher/timekeeping#tai-truong-" + day.assignment().getSchoolId(),
                    "normal",
                    "lms",
                    List.of(userId),
                    null,
                    PunchReminders.push(day.expiry(direction))));
            return true;
        } catch (RuntimeException ex) {
            log.warn("School punch reminder failed for user {}: {}", userId, ex.getClass().getSimpleName());
            return false;
        }
    }
}
