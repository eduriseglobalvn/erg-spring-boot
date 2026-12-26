package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.LessonReportNotifier;
import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogPeriod;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogReopenRequest;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogReview;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogStats;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeekApproval;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeekEvent;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogReader.Row;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogWeekLock.Event;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogWeekLock.Week;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Phòng đào tạo reads a school's class log and confirms it per teacher and week; a confirmed week is locked until it is reopened. */
@Service
public class LessonLogReviewUseCase {

    private static final Logger log = LoggerFactory.getLogger(LessonLogReviewUseCase.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final String TEACHER_PAGE = "/teacher/class-log?tab=teacher";
    private static final String ADMIN_PAGE = "/admin/training/lesson-reports";

    private final LessonScheduleReadPort schedule;
    private final LessonLogReader reader;
    private final LessonLogWeekLock weeks;
    private final UserDirectoryPort users;
    private final LessonReportNotifier notifier;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public LessonLogReviewUseCase(LessonScheduleReadPort schedule, LessonLogReader reader, LessonLogWeekLock weeks,
                                  UserDirectoryPort users, LessonReportNotifier notifier, JdbcTemplate jdbc, Clock clock) {
        this.schedule = schedule;
        this.reader = reader;
        this.weeks = weeks;
        this.users = users;
        this.notifier = notifier;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * The log of one week per MAIN teacher and school: of a school, of a teacher at every school, or both.
     * {@code allowedSchools} null means every school.
     */
    @Transactional(readOnly = true)
    public List<LessonLogReview> review(String tenantId, String weekStart, String schoolId, String teacherId, Collection<String> allowedSchools) {
        if (schoolId == null && teacherId == null) throw new BadRequestException("A school or a teacher is required.");
        LocalDate monday = LessonLogQueryUseCase.monday(weekStart);
        Collection<String> schools = LessonReportService.schools(schoolId, allowedSchools);
        List<LessonSlot> slots = teacherId == null ? schedule.publishedWeekSlots(tenantId, monday, monday.plusDays(6), schools, null)
                : schedule.teacherSlots(tenantId, teacherId, monday, monday.plusDays(6)).stream()
                        .filter(s -> s.schoolId() != null && (schools == null || schools.contains(s.schoolId()))).toList();
        Map<Week, List<LessonLogPeriod>> byWeek = new HashMap<>();
        for (Row row : reader.rows(tenantId, slots, clock.instant())) {
            for (String teacher : row.slot().mainTeacherIds()) {
                if (teacherId != null && !teacherId.equals(teacher)) continue;
                byWeek.computeIfAbsent(new Week(teacher, row.slot().schoolId(), monday), k -> new ArrayList<>()).add(row.period());
            }
        }
        Set<String> teachers = byWeek.keySet().stream().map(Week::teacherId).collect(Collectors.toSet());
        Map<Week, List<Event>> history = weeks.history(tenantId, teachers, monday, monday);
        Map<String, String> names = names(tenantId, teachers, history.values());
        Map<String, String> schoolNames = schoolNames(tenantId, byWeek.keySet().stream().map(Week::schoolId).collect(Collectors.toSet()));
        return byWeek.entrySet().stream().map(e -> new LessonLogReview(e.getKey().teacherId(), names.getOrDefault(e.getKey().teacherId(), ""), e.getValue(),
                        LessonLogReader.stats(e.getValue()), upcoming(e.getValue()),
                        approval(e.getKey().schoolId(), schoolNames.getOrDefault(e.getKey().schoolId(), ""),
                                history.getOrDefault(e.getKey(), List.of()), names)))
                .sorted(Comparator.comparing(LessonLogReview::teacherName).thenComparing(r -> r.approval().schoolName())).toList();
    }

    /** The teacher's own weeks that Phòng đào tạo ever confirmed, one per school. */
    @Transactional(readOnly = true)
    public List<LessonLogWeekApproval> approvals(String tenantId, String teacherId, LocalDate monday) {
        Map<Week, List<Event>> history = weeks.history(tenantId, List.of(teacherId), monday, monday);
        if (history.isEmpty()) return List.of();
        Map<String, String> names = names(tenantId, Set.of(), history.values());
        Map<String, String> schools = schoolNames(tenantId, history.keySet().stream().map(Week::schoolId).collect(Collectors.toSet()));
        return history.entrySet().stream()
                .map(e -> approval(e.getKey().schoolId(), schools.getOrDefault(e.getKey().schoolId(), ""), e.getValue(), names))
                .sorted(Comparator.comparing(LessonLogWeekApproval::schoolName)).toList();
    }

    /** {@code allowedSchools} null means every school. */
    @Transactional(readOnly = true)
    public List<LessonLogReopenRequest> openRequests(String tenantId, Collection<String> allowedSchools) {
        Map<Week, Event> open = weeks.openRequests(tenantId, allowedSchools);
        if (open.isEmpty()) return List.of();
        Map<String, String> names = names(tenantId, open.keySet().stream().map(Week::teacherId).collect(Collectors.toSet()), List.of());
        Map<String, String> schools = schoolNames(tenantId, open.keySet().stream().map(Week::schoolId).collect(Collectors.toSet()));
        return open.entrySet().stream().map(e -> new LessonLogReopenRequest(e.getKey().teacherId(),
                names.getOrDefault(e.getKey().teacherId(), ""), e.getKey().schoolId(), schools.getOrDefault(e.getKey().schoolId(), ""),
                e.getKey().monday(), e.getValue().note(), e.getValue().at().toString())).toList();
    }

    /** Confirms and locks the week. Every period must be over and logged; a week already locked is left as it is. */
    @Transactional
    public LessonLogWeekApproval approve(String tenantId, String actorId, String teacherId, String schoolId, String weekStart) {
        Week week = held(tenantId, teacherId, schoolId, weekStart);
        if (!LessonLogWeekLock.locked(historyOf(tenantId, week))) {
            List<LessonLogPeriod> periods = reader.rows(tenantId,
                            schedule.teacherSlots(tenantId, teacherId, week.monday(), week.monday().plusDays(6)).stream()
                                    .filter(s -> schoolId.equals(s.schoolId())).toList(), clock.instant())
                    .stream().map(Row::period).toList();
            LessonLogStats stats = LessonLogReader.stats(periods);
            if (periods.isEmpty() || stats.pending() > 0 || upcoming(periods) > 0) throw LessonLogException.weekNotComplete();
            weeks.append(tenantId, week, LessonLogWeekLock.APPROVED, actorId, null, clock.instant());
        }
        return current(tenantId, week);
    }

    /** The teacher asks to edit a locked week; the person who confirmed it is told, and every admin sees the open request. */
    @Transactional
    public LessonLogWeekApproval requestReopen(String tenantId, String teacherId, String schoolId, String weekStart, String reason) {
        String note = note(reason);
        if (note == null) throw new BadRequestException("A reason is required.");
        Week week = held(tenantId, teacherId, schoolId, weekStart);
        List<Event> history = requireLocked(tenantId, week);
        if (!LessonLogWeekLock.reopenRequested(history)) {
            weeks.append(tenantId, week, LessonLogWeekLock.REOPEN_REQUESTED, teacherId, note, clock.instant());
            String approver = history.stream().filter(e -> LessonLogWeekLock.APPROVED.equals(e.action())).toList().getLast().actorId();
            tell(tenantId, teacherId, week, "requested", approver, "Yêu cầu sửa sổ đầu bài",
                    names(tenantId, Set.of(teacherId), List.of()).getOrDefault(teacherId, "Giáo viên") + " xin sửa sổ đầu bài tuần "
                            + range(week) + ": " + note, ADMIN_PAGE, "lcms");
        }
        return current(tenantId, week);
    }

    /** Unlocks the week, asked for or not; the earlier confirmation stays in the history. */
    @Transactional
    public LessonLogWeekApproval reopen(String tenantId, String actorId, String teacherId, String schoolId, String weekStart, String reason) {
        Week week = held(tenantId, teacherId, schoolId, weekStart);
        requireLocked(tenantId, week);
        return answer(tenantId, actorId, week, LessonLogWeekLock.REOPENED, note(reason), "Sổ đầu bài đã được mở lại",
                "Bạn sửa được sổ đầu bài tuần " + range(week) + ". Sửa xong, Phòng đào tạo sẽ xác nhận lại.");
    }

    @Transactional
    public LessonLogWeekApproval declineReopen(String tenantId, String actorId, String teacherId, String schoolId, String weekStart, String reason) {
        Week week = held(tenantId, teacherId, schoolId, weekStart);
        if (!LessonLogWeekLock.reopenRequested(historyOf(tenantId, week))) throw LessonLogException.noReopenRequest();
        return answer(tenantId, actorId, week, LessonLogWeekLock.REOPEN_DECLINED, note(reason), "Yêu cầu sửa sổ đầu bài bị từ chối",
                "Sổ đầu bài tuần " + range(week) + " vẫn khoá.");
    }

    private LessonLogWeekApproval answer(String tenantId, String actorId, Week week, String action, String note, String title, String body) {
        weeks.append(tenantId, week, action, actorId, note, clock.instant());
        tell(tenantId, actorId, week, action, week.teacherId(), title, note == null ? body : body + " Ghi chú: " + note, TEACHER_PAGE, "lms");
        return current(tenantId, week);
    }

    private Week held(String tenantId, String teacherId, String schoolId, String weekStart) {
        Week week = new Week(teacherId, schoolId, LessonLogQueryUseCase.monday(weekStart));
        weeks.hold(tenantId, teacherId, week.monday());
        return week;
    }

    private List<Event> historyOf(String tenantId, Week week) {
        return weeks.history(tenantId, List.of(week.teacherId()), week.monday(), week.monday()).getOrDefault(week, List.of());
    }

    private List<Event> requireLocked(String tenantId, Week week) {
        List<Event> history = historyOf(tenantId, week);
        if (!LessonLogWeekLock.locked(history)) throw LessonLogException.weekNotLocked();
        return history;
    }

    private LessonLogWeekApproval current(String tenantId, Week week) {
        List<Event> history = historyOf(tenantId, week);
        return approval(week.schoolId(), schoolNames(tenantId, Set.of(week.schoolId())).getOrDefault(week.schoolId(), ""), history,
                names(tenantId, Set.of(), List.of(history)));
    }

    private static LessonLogWeekApproval approval(String schoolId, String schoolName, List<Event> history, Map<String, String> names) {
        return new LessonLogWeekApproval(schoolId, schoolName, LessonLogWeekLock.locked(history), LessonLogWeekLock.reopenRequested(history),
                history.stream().map(e -> new LessonLogWeekEvent(String.valueOf(e.seq()), e.action(), names.get(e.actorId()), e.note(),
                        e.at().toString())).toList());
    }

    static int upcoming(List<LessonLogPeriod> periods) {
        return (int) periods.stream().filter(p -> !p.happened()).count();
    }

    private void tell(String tenantId, String actorId, Week week, String what, String recipient, String title, String body,
                      String page, String portal) {
        try {
            notifier.notify(tenantId, actorId, "lesson-log-week:" + what + ":" + week.teacherId() + ":" + week.schoolId() + ":"
                    + week.monday() + ":" + clock.millis(), recipient, title, body, page, portal);
        } catch (RuntimeException ex) {
            log.warn("Class log notice failed for user {}: {}", recipient, ex.getClass().getSimpleName());
        }
    }

    private static String range(Week week) {
        return DAY.format(week.monday()) + "–" + DAY.format(week.monday().plusDays(6));
    }

    private static String note(String value) {
        if (value == null || value.isBlank()) return null;
        String trimmed = value.trim();
        if (trimmed.length() > 500) throw new BadRequestException("The note exceeds 500 characters.");
        return trimmed;
    }

    private Map<String, String> names(String tenantId, Collection<String> teacherIds, Collection<List<Event>> histories) {
        Set<String> ids = new java.util.HashSet<>(teacherIds);
        histories.forEach(events -> events.forEach(e -> ids.add(e.actorId())));
        return ids.isEmpty() ? Map.of() : users.findByTenantIdAndIds(tenantId, ids).stream()
                .collect(Collectors.toMap(UserAccountProjection::id, UserAccountProjection::fullName, (a, b) -> a));
    }

    private Map<String, String> schoolNames(String tenantId, Set<String> schoolIds) {
        Map<String, String> result = new HashMap<>();
        schoolIds.forEach(id -> jdbc.query("select name from education_units where tenant_id = ? and id = ?",
                rs -> { result.put(id, rs.getString(1)); }, tenantId, id));
        return result;
    }
}
