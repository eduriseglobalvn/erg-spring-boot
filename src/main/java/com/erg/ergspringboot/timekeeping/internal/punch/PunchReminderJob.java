package com.erg.ergspringboot.timekeeping.internal.punch;

import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.notifications.NotificationPushOptions;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders.Due;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reminds people of a missing punch at the times of the policy ({@link PunchReminders}): IN some minutes after the
 * shift starts, OUT some minutes after it ends. It keeps trying for {@link #LIFETIME}, so a restart at 9:00 loses
 * nothing; the outbox key {@code tk-in|tk-out:{userId}:{workDate}} keeps it to one message per person, day and kind.
 */
@Component
public class PunchReminderJob {

    static final String JOB_NAME = "timekeeping-punch-reminder";
    /** After this long a reminder is stale: no longer sent, and dropped by the push service. */
    public static final Duration LIFETIME = Duration.ofHours(2);
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Logger log = LoggerFactory.getLogger(PunchReminderJob.class);

    private final TkShiftRepository shifts;
    private final TkPunchRepository punches;
    private final TkRequestRepository requests;
    private final UserRepository users;
    private final WorkContextResolver context;
    private final PunchReminders reminders;
    private final NotificationAdminOperations notifications;
    private final ClusterJobLock jobLock;
    private final Clock clock;

    PunchReminderJob(TkShiftRepository shifts, TkPunchRepository punches, TkRequestRepository requests,
            UserRepository users, WorkContextResolver context, PunchReminders reminders,
            NotificationAdminOperations notifications, ClusterJobLock jobLock, Clock clock) {
        this.shifts = shifts;
        this.punches = punches;
        this.requests = requests;
        this.users = users;
        this.context = context;
        this.reminders = reminders;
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
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), WorkContextResolver.ZONE);
        List<String> tenants;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            tenants = shifts.findTenantIds();
        }
        int sent = 0;
        for (String tenantId : tenants) {
            try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, null, "system"))) {
                sent += remindTenant(tenantId, now);
            } catch (RuntimeException ex) {
                log.warn("Punch reminders failed for tenant {}: {}", tenantId, ex.getClass().getSimpleName());
            }
        }
        return sent;
    }

    private record Overdue(String userId, String schoolId, TkShift shift, Due due) {}

    private int remindTenant(String tenantId, LocalDateTime now) {
        LocalDate date = now.toLocalDate();
        // nights and days without a shift: stop before reading anybody
        if (context.tenantShifts(tenantId).stream().noneMatch(s -> !now.isBefore(date.atTime(s.getStartTime()))
                && Arrays.asList(s.getWeekdays()).contains(date.getDayOfWeek().getValue()))) {
            return 0;
        }
        List<Overdue> overdue = overdue(tenantId, date, now);
        if (overdue.isEmpty()) return 0;
        Set<String> away = requests.findApprovedOn(tenantId, date).stream()
                .filter(PunchReminders::excuses).map(TkRequest::getUserId).collect(Collectors.toSet());
        Map<String, Boolean> closed = new HashMap<>();
        int sent = 0;
        for (Overdue m : overdue) {
            if (away.contains(m.userId()) || closed.computeIfAbsent(m.schoolId(), school ->
                    context.isLocked(tenantId, school, date) || reminders.dayOff(tenantId, school, date, m.shift()))) {
                continue;
            }
            if (send(tenantId, m, date)) sent++;
        }
        return sent;
    }

    /** Everyone who punches and has a reminder due now, before leave and days off are looked at. */
    private List<Overdue> overdue(String tenantId, LocalDate date, LocalDateTime now) {
        Map<String, String> schoolOf = context.schoolsOf(tenantId,
                users.findActiveUserIdsHoldingPermission(tenantId, DayAggregationService.SELF_PERMISSION, date), date);
        if (schoolOf.isEmpty()) return List.of();
        Map<String, List<TkPunch>> punchesOf = punches.findByTenantIdAndUserIdInAndWorkDateBetweenOrderByServerTimeAscCodeAsc(
                tenantId, schoolOf.keySet(), date, date).stream().collect(Collectors.groupingBy(TkPunch::getUserId));
        List<Overdue> overdue = new ArrayList<>();
        schoolOf.forEach((userId, schoolId) -> context.shiftFor(tenantId, schoolId, date).ifPresent(shift -> {
            List<TkPunch> own = punchesOf.getOrDefault(userId, List.of());
            PunchReminders.due(shift, context.policyFor(tenantId, schoolId, date),
                            DayAggregationService.firstIn(own).isPresent(), DayAggregationService.latestOut(own).isPresent(), now)
                    .filter(due -> now.isBefore(due.at().plus(LIFETIME)))
                    .ifPresent(due -> overdue.add(new Overdue(userId, schoolId, shift, due)));
        }));
        return overdue;
    }

    private boolean send(String tenantId, Overdue m, LocalDate date) {
        boolean in = m.due().direction() == PunchDirection.IN;
        TkShift shift = m.shift();
        try {
            notifications.send(tenantId, "system", new AdminSendRequest(
                    (in ? "tk-in:" : "tk-out:") + m.userId() + ":" + date,
                    in ? "TIMEKEEPING_PUNCH_REMINDER" : "TIMEKEEPING_PUNCH_OUT_REMINDER",
                    "timekeeping_shift",
                    shift.getId(),
                    in ? "Bạn chưa chấm vào" : "Bạn chưa chấm ra",
                    shift.getName() + (in ? " bắt đầu lúc " + shift.getStartTime().format(HH_MM)
                            : " kết thúc lúc " + shift.getEndTime().format(HH_MM)) + ". Bấm để chấm công.",
                    "/teacher/timekeeping",
                    "normal",
                    "lms",
                    List.of(m.userId()),
                    null,
                    Map.of(NotificationPushOptions.URGENCY, NotificationPushOptions.URGENCY_HIGH,
                            NotificationPushOptions.OPEN, NotificationPushOptions.OPEN_ACTION,
                            NotificationPushOptions.EXPIRES_AT,
                            m.due().at().plus(LIFETIME).atZone(WorkContextResolver.ZONE).toInstant().toString())));
            return true;
        } catch (RuntimeException ex) {
            log.warn("Punch reminder failed for user {}: {}", m.userId(), ex.getClass().getSimpleName());
            return false;
        }
    }
}
