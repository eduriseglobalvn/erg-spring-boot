package com.erg.ergspringboot.timekeeping.internal.teaching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.erg.ergspringboot.calendar.CalendarHolidayPort;
import com.erg.ergspringboot.calendar.CalendarOperations;
import com.erg.ergspringboot.calendar.LessonReportCounter;
import com.erg.ergspringboot.calendar.TeachingScheduleOperations;
import com.erg.ergspringboot.common.request.calendar.CalendarRequests.CalendarEventDeleteRequest;
import com.erg.ergspringboot.calendar.TeachingScheduleITBase;
import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.timekeeping.TeachingViews.ConfirmTeachingCommand;
import com.erg.ergspringboot.timekeeping.TeachingViews.MyTeachingMonth;
import com.erg.ergspringboot.timekeeping.TeachingViews.ReportTeachingIssueCommand;
import com.erg.ergspringboot.timekeeping.TeachingViews.TeachingExport;
import com.erg.ergspringboot.timekeeping.TeachingViews.TeachingMonthSheet;
import com.erg.ergspringboot.timekeeping.PeriodStage;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetAll;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetAllRow;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.admin.TimesheetService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * CBG B6 on a real database: counting by role, cancelled and draft periods, confirmation, going back to PENDING when
 * the timetable moves, HR close with its snapshot, and the lesson-report counter the calendar asks for. The clock is
 * Thu 12/11/2026, so October 2026 is over.
 */
class TeachingHoursIT extends TeachingScheduleITBase {

    private static final YearMonth OCT = YearMonth.of(2026, 10);

    @Autowired TeachingHoursService hours;
    @Autowired TeachingMonthService months;
    @Autowired TimesheetService sheets;
    @Autowired LessonReportCounter reports;
    @Autowired CalendarOperations calendar;
    @Autowired CalendarHolidayPort holidays;
    @Autowired TeachingScheduleOperations schedule;

    private String tenant;
    private String school;
    private String classId;
    private String subject;
    private String batch;
    private String main;
    private String assistant;

    private String codeOf(Runnable action) {
        return ((ApiException) org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, action::run)).getCode();
    }

    private String publishedEvent(String date, String teacher, String assistantId) {
        return event(tenant, batch, school, classId, subject, "PUBLISHED", at(date, "08:00"), 1, teacher, assistantId, null);
    }

    /** «Công của tôi» cancelled[] shows lessons that fell through, never rows an edit or a draft rewrite superseded. */
    @Test
    void cancelledListShowsOnlyLessonsThatFellThroughAndEachCancelPathWritesItsReason() {
        tenant = id();
        school = school(tenant, "THCS Nguyen Du");
        classId = classroom(tenant, school, "6A6");
        subject = subject(tenant, "Tin hoc");
        main = user(tenant, "Nguyen Quoc Vuong");
        String admin = user(tenant, "Giao vu");
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        String draftBatch = batch(tenant, school, "DRAFT", "Nhap");
        String batch2 = batch(tenant, school, "PUBLISHED", "HK1 bis");
        YearMonth nov = YearMonth.of(2026, 11);
        String holiday = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-17", "08:00"), 1, main, null, null);
        String adminCancelled = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-18", "08:00"), 1, main, null, null);
        String draftDeleted = event(tenant, draftBatch, school, classId, subject, "DRAFT", at("2026-11-19", "08:00"), 1, main, null, null);
        String replaced = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-20", "08:00"), 1, main, null, null);
        String batchCancelled = event(tenant, batch2, school, classId, subject, "PUBLISHED", at("2026-11-24", "08:00"), 1, main, null, null);
        String teacherDeleted = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-26", "08:00"), 1, main, null, null);
        String teacherDraftDeleted = event(tenant, draftBatch, school, classId, subject, "DRAFT", at("2026-11-27", "08:00"), 1, main, null, null);
        String kept = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-30", "08:00"), 1, main, null, null);

        holidays.cancelPeriods(tenant, school, List.of(LocalDate.of(2026, 11, 17)), id(), "Le", admin);
        calendar.delete(tenant, new CalendarEventDeleteRequest(tenant, adminCancelled), admin);
        calendar.delete(tenant, new CalendarEventDeleteRequest(tenant, draftDeleted), admin);
        // a bulk create with DELETE_CONFLICTING writes REPLACED (unit-tested in CalendarCommandUseCaseTest); seed the row here
        write("update teaching_schedule_events set status = 'CANCELLED', cancel_reason = 'REPLACED' where id = ?", replaced);
        schedule.cancelBatch(tenant, batch2, schedule.draft(tenant, batch2).batch().version(), admin);
        calendar.deleteTeacherSchedule(tenant, main, List.of(school), "2026-11-26", "2026-11-27", admin);

        assertThat(reasonOf(holiday)).isEqualTo("HOLIDAY");
        assertThat(reasonOf(adminCancelled)).isEqualTo("ADMIN_CANCEL");
        assertThat(reasonOf(draftDeleted)).isEqualTo("DRAFT_REMOVED");
        assertThat(reasonOf(batchCancelled)).isEqualTo("BATCH_CANCELLED");
        assertThat(reasonOf(teacherDeleted)).isEqualTo("ADMIN_CANCEL");
        assertThat(reasonOf(teacherDraftDeleted)).isEqualTo("DRAFT_REMOVED");
        assertThat(reasonOf(kept)).isNull();

        MyTeachingMonth mine = hours.my(tenant, main, nov);
        assertThat(mine.total()).isEqualTo(1);
        assertThat(mine.cancelled()).extracting(c -> c.eventId())
                .containsExactlyInAnyOrder(holiday, adminCancelled, batchCancelled, teacherDeleted);
    }

    private String reasonOf(String eventId) {
        return jdbc.queryForObject("select cancel_reason from teaching_schedule_events where id = ?", String.class, eventId);
    }

    @Test
    void theMonthIsCountedPerRoleConfirmedReopenedByTheTimetableAndClosed() {
        tenant = id();
        school = school(tenant, "THCS Nguyen Du");
        classId = classroom(tenant, school, "6A6");
        subject = subject(tenant, "Tin hoc");
        main = user(tenant, "Nguyen Quoc Vuong");
        assistant = user(tenant, "Tran Tro Giang");
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        String first = publishedEvent("2026-10-06", main, assistant);
        String second = publishedEvent("2026-10-13", main, null);
        String cancelled = event(tenant, batch, school, classId, subject, "CANCELLED", at("2026-10-14", "08:00"), 1, main, null, null);
        write("update teaching_schedule_events set cancel_reason = 'ADMIN_CANCEL' where id = ?", cancelled);
        event(tenant, batch, school, classId, subject, "DRAFT", at("2026-10-15", "08:00"), 1, main, null, null);

        // counting: cancelled and draft periods never count, the assistant has a sheet of their own
        MyTeachingMonth mine = hours.my(tenant, main, OCT);
        assertThat(mine.total()).isEqualTo(2);
        assertThat(mine.assistantTotal()).isZero();
        assertThat(mine.weeks()).extracting(w -> w.label()).containsExactly("01-02", "05-09", "12-16", "19-23", "26-31");
        assertThat(mine.rows()).hasSize(1);
        assertThat(mine.rows().get(0).weekTotals()).containsExactly(0, 1, 1, 0, 0);
        assertThat(mine.cancelled()).extracting(c -> c.eventId()).containsExactly(cancelled);
        assertThat(mine.deadline()).isEqualTo(LocalDate.of(2026, 11, 16));
        assertThat(mine.status()).isEqualTo("COLLECTING");
        assertThat(mine.missingReports()).hasSize(2);
        MyTeachingMonth helper = hours.my(tenant, assistant, OCT);
        assertThat(helper.total()).isZero();
        assertThat(helper.assistantTotal()).isEqualTo(1);
        assertThat(helper.assistantRows()).hasSize(1);
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").rows()).extracting(r -> r.teacherName()).containsExactly("Nguyen Quoc Vuong");
        assertThat(hours.monthSheet(tenant, OCT, "ASSISTANT").rows()).extracting(r -> r.teacherName()).containsExactly("Tran Tro Giang");
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").teacherCount()).isEqualTo(2);

        var page = hours.periods(tenant, "MAIN", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), null, null, null, 0);
        assertThat(page.total()).isEqualTo(2);
        assertThat(mine.closedAt()).isNull();
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").closedAt()).isNull();
        var myPage = hours.myPeriods(tenant, main, OCT, "MAIN", 0);
        assertThat(myPage.total()).isEqualTo(2);
        assertThat(myPage.rows()).extracting(r -> r.teacherName()).containsOnly("Nguyen Quoc Vuong");
        assertThat(hours.myPeriods(tenant, main, OCT, "ASSISTANT", 0).total()).isZero();
        assertThat(hours.myPeriods(tenant, assistant, OCT, "ASSISTANT", 0).total()).isEqualTo(1);
        assertThat(page.rows().get(0).from()).isEqualTo("08:00");
        assertThat(page.rows().get(0).to()).isEqualTo("08:45");
        assertThat(page.rows().get(0).weekday()).isEqualTo(2);
        assertThat(hours.periods(tenant, "ASSISTANT", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), null, null, "6a6", 0).total())
                .isEqualTo(1);

        // B8 export: one JSON for the whole year, both roles, only months that have periods
        var export = hours.export(tenant, 2026);
        assertThat(export.year()).isEqualTo(2026);
        assertThat(export.mainPeriods()).hasSize(2);
        assertThat(export.assistantPeriods()).hasSize(1);
        assertThat(export.mainMonths()).extracting(m -> m.month()).containsExactly("2026-10");
        assertThat(export.assistantMonths()).extracting(m -> m.month()).containsExactly("2026-10");
        assertThat(export.mainMonths().get(0).rows()).extracting(r -> r.teacherName()).containsExactly("Nguyen Quoc Vuong");
        assertThat(hours.export(tenant, 2025).mainMonths()).isEmpty();

        // the lesson-report counter the calendar asks for reads the class log
        write("insert into lms_lesson_log_entries (id, tenant_id, event_id, lesson_date, period_no, class_id, subject_id,"
                + " teacher_user_id, ppct_period, actual_period, status, confirmed_at, version)"
                + " values (?, ?, ?, date '2026-10-06', 1, ?, ?, ?, 1, 1, 'CONFIRMED', now(), 0)", id(), tenant, first, classId, subject, main);
        assertThat(reports.reported(tenant, List.of(first, second))).isEqualTo(Set.of(first));
        assertThat(hours.my(tenant, main, OCT).missingReports()).extracting(m -> m.eventId()).containsExactly(second);

        // confirmation checks the numbers and the version
        assertThat(codeOf(() -> months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(3, 0, 0)))).isEqualTo("TOTAL_CHANGED");
        assertThat(codeOf(() -> months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(2, 0, 9)))).isEqualTo("STALE_VERSION");
        assertThat(codeOf(() -> months.confirm(tenant, user(tenant, "Khong day"), OCT, new ConfirmTeachingCommand(0, 0, 0))))
                .isEqualTo("NO_TEACHING_PERIODS");
        assertThat(months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(2, 0, 0)).status()).isEqualTo("CONFIRMED");
        assertThat(codeOf(() -> months.reportIssue(tenant, main, OCT, new ReportTeachingIssueCommand("  ")))).isEqualTo("NOTE_REQUIRED");

        // the timetable adds a period: the confirmed teacher goes back to PENDING and the sheet shows the new total
        publishedEvent("2026-10-20", main, null);
        assertThat(months.recheck(tenant, OCT)).isEqualTo(1);
        MyTeachingMonth changed = hours.my(tenant, main, OCT);
        assertThat(changed.total()).isEqualTo(3);
        assertThat(changed.confirmation().status()).isEqualTo("PENDING");

        // HR cannot close until everyone confirmed, then the snapshot freezes both sheets
        assertThat(codeOf(() -> months.close(tenant, "hr", OCT, false))).isEqualTo("NOT_ALL_CONFIRMED");
        months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(3, 0, changed.confirmation().version()));
        months.reportIssue(tenant, assistant, OCT, new ReportTeachingIssueCommand("Thieu tiet"));
        assertThat(hours.my(tenant, assistant, OCT).confirmation().status()).isEqualTo("ISSUE_REPORTED");
        assertThat(codeOf(() -> months.close(tenant, "hr", OCT, false))).isEqualTo("NOT_ALL_CONFIRMED");
        months.confirm(tenant, assistant, OCT, new ConfirmTeachingCommand(0, 1, hours.my(tenant, assistant, OCT).confirmation().version()));
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").status()).isEqualTo("READY");
        months.close(tenant, "hr", OCT, true);

        publishedEvent("2026-10-21", main, null);
        MyTeachingMonth frozen = hours.my(tenant, main, OCT);
        assertThat(frozen.status()).isEqualTo("CLOSED");
        assertThat(frozen.total()).isEqualTo(3);
        assertThat(frozen.closedAt()).isNotNull();
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").closedAt()).isEqualTo(frozen.closedAt());
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").rows().get(0).total()).isEqualTo(3);
        assertThat(hours.monthSheet(tenant, OCT, "ASSISTANT").rows().get(0).total()).isEqualTo(1);
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").status()).isEqualTo("CLOSED");
        assertThat(codeOf(() -> months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(4, 0, 0)))).isEqualTo("MONTH_CLOSED");
        assertThat(jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ? and action = 'CLOSE_TEACHING_MONTH'",
                Integer.class, tenant)).isEqualTo(1);
        // the close is audited: who, which month, how many teachers and periods were frozen
        var audit = jdbc.queryForMap("select actor_id, target_id, detail::text as detail from tk_audit_log"
                + " where tenant_id = ? and action = 'CLOSE_TEACHING_MONTH'", tenant);
        assertThat(audit.get("actor_id")).isEqualTo("hr");
        assertThat(audit.get("target_id")).isEqualTo("2026-10");
        assertThat((String) audit.get("detail")).contains("\"teachers\": 2", "\"mainPeriods\": 3", "\"assistantPeriods\": 1");
        assertThat(hours.export(tenant, 2026).mainMonths()).extracting(m -> m.month()).contains("2026-10");

        // reopening needs a reason, brings back the live timetable (the period added meanwhile) and asks to confirm again
        assertThat(codeOf(() -> months.reopen(tenant, "hr", OCT, " "))).isEqualTo("REASON_REQUIRED");
        months.reopen(tenant, "hr", OCT, "Con tiet chua bao giang");
        MyTeachingMonth reopened = hours.my(tenant, main, OCT);
        assertThat(reopened.status()).isNotEqualTo("CLOSED");
        assertThat(reopened.total()).isEqualTo(4);
        assertThat(reopened.confirmation().status()).isEqualTo("PENDING");
        assertThat(codeOf(() -> months.reopen(tenant, "hr", OCT, "Lan nua"))).isEqualTo("MONTH_NOT_CLOSED");
        assertThat(jdbc.queryForObject("select detail->>'reason' from tk_audit_log where tenant_id = ? and action ="
                + " 'REOPEN_TEACHING_MONTH'", String.class, tenant)).isEqualTo("Con tiet chua bao giang");
        assertThat(jdbc.queryForObject("select count(*) from tk_teaching_month_lines where tenant_id = ?", Integer.class, tenant))
                .isZero();

        // an issue the teacher reported outlives the timetable change that sends them back to PENDING
        months.reportIssue(tenant, main, OCT, new ReportTeachingIssueCommand("Thieu tiet thu 6"));
        publishedEvent("2026-10-22", main, null);
        months.recheck(tenant, OCT);
        assertThat(hours.my(tenant, main, OCT).confirmation()).satisfies(c -> {
            assertThat(c.status()).isEqualTo("PENDING");
            assertThat(c.issueNote()).isEqualTo("Thieu tiet thu 6");
        });

        // periods still unreported hold the close back, and closing again after a reopen works
        months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(5, 0, hours.my(tenant, main, OCT).confirmation().version()));
        assertThat(codeOf(() -> months.close(tenant, "hr", OCT, false))).isEqualTo("MISSING_REPORTS");
        months.close(tenant, "hr", OCT, true);
        assertThat(hours.my(tenant, main, OCT).total()).isEqualTo(5);
    }

    /** Two admins closing the same month together: one freezes it, the other finds it closed; one snapshot, one audit row. */
    /** The clock is 08:00 on 12/11: a period later that day is not taught yet, with or without a search (BUG-134). */
    @Test
    void aPeriodLaterTodayIsNotCountedYet() {
        tenant = id();
        school = school(tenant, "THCS Nguyen Du");
        classId = classroom(tenant, school, "6A6");
        subject = subject(tenant, "Tin hoc");
        main = user(tenant, "Nguyen Quoc Vuong");
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-12", "07:00"), 1, main, null, null);
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-12", "14:30"), 1, main, null, null);
        LocalDate day = LocalDate.of(2026, 11, 12);

        assertThat(hours.periods(tenant, "MAIN", day, day, null, null, null, 0).total()).isEqualTo(1);
        assertThat(hours.periods(tenant, "MAIN", day, day, null, null, "6a6", 0).total()).isEqualTo(1);
    }

    /** Ticket 501: school level from the class grade, the period number per half-day, the export in the page's order. */
    @Test
    void rowsCarryTheSchoolLevelAndTheSessionPeriodAndTheExportKeepsThePageOrder() {
        tenant = id();
        school = school(tenant, "THCS B");
        String otherSchool = school(tenant, "THCS A");
        subject = subject(tenant, "Tin hoc");
        main = user(tenant, "GV mot");
        classId = classroom(tenant, school, "8A1");
        String classA = classroom(tenant, otherSchool, "6A1");
        write("update academic_classes set grade = 'grade-8' where id = ?", classId);
        write("update academic_classes set grade = 'grade-10' where id = ?", classA);
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        String batchA = batch(tenant, otherSchool, "PUBLISHED", "A");
        String standard = template(tenant, true, 5);
        String shortMorning = template(tenant, false, 4);
        // another tenant's default must never be read
        template(id(), true, 2);
        write("update teaching_schedule_batches set period_template_id = ? where id = ?", standard, batch);
        // otherSchool: no template on the batch, the school's assignment decides
        write("insert into school_period_templates (school_id, template_id, tenant_id, effective_from)"
                + " values (?, ?, ?, date '2026-01-01')", otherSchool, shortMorning, tenant);

        // same instant and period in both schools: only the school name decides, THCS A first
        session(event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-06", "14:00"), 7, main, null, null), "AFTERNOON");
        session(event(tenant, batchA, otherSchool, classA, subject, "PUBLISHED", at("2026-10-06", "14:00"), 7, main, null, null), "AFTERNOON");
        // already stored relative to the afternoon
        session(event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-07", "14:00"), 1, main, null, null), "AFTERNOON");

        LocalDate from = LocalDate.of(2026, 10, 1);
        LocalDate to = LocalDate.of(2026, 10, 31);
        var page = hours.periods(tenant, "MAIN", from, to, null, null, null, 0).rows();
        assertThat(page).extracting(r -> r.schoolName(), r -> r.schoolLevel(), r -> r.periodNo(), r -> r.sessionPeriod())
                .containsExactly(tuple("THCS A", 3, 7, 3), tuple("THCS B", 2, 7, 2), tuple("THCS B", 2, 1, 1));
        assertThat(hours.periods(tenant, "MAIN", from, to, null, null, "tin", 0).rows()).isEqualTo(page);
        assertThat(hours.export(tenant, 2026).mainPeriods()).isEqualTo(page);
    }

    /** Ticket 501: a period counts in the month it is taught (Vietnam date), also when a week spans two months. */
    @Test
    void aWeekAcrossTwoMonthsIsSplitByTheDayTaught() {
        seedOneClass();
        String[] days = {"2026-09-28", "2026-09-29", "2026-09-30", "2026-10-01", "2026-10-02"};
        int[] periods = {2, 4, 4, 2, 4};
        for (int d = 0; d < days.length; d++) {
            for (int p = 1; p <= periods[d]; p++) {
                event(tenant, batch, school, classId, subject, "PUBLISHED", at(days[d], "%02d:00".formatted(6 + p)), p, main, null, null);
            }
        }
        // 00:30 on 1/10 in Vietnam is still 30/9 in UTC
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-01", "00:30"), 5, main, null, null);

        assertThat(hours.monthSheet(tenant, YearMonth.of(2026, 9), "MAIN").rows()).singleElement().satisfies(r -> {
            assertThat(r.total()).isEqualTo(10);
            assertThat(r.weekTotals()).containsExactly(0, 0, 0, 0, 10);
        });
        assertThat(hours.monthSheet(tenant, OCT, "MAIN").rows()).singleElement().satisfies(r -> {
            assertThat(r.total()).isEqualTo(7);
            assertThat(r.weekTotals()[0]).isEqualTo(7);
        });
    }

    /** Ticket 555: regular / visiting from the employee profile, in the SQL page and in the expanded (search) path. */
    @Test
    void theTeacherTypeFilterNarrowsTheTotalSheet() {
        tenant = id();
        school = school(tenant, "THCS A");
        String schoolB = school(tenant, "THCS B");
        classId = classroom(tenant, school, "6A1");
        String classB = classroom(tenant, schoolB, "7B1");
        subject = subject(tenant, "Tin hoc");
        String regular = user(tenant, "GV co huu");
        String visiting = user(tenant, "GV thinh giang");
        String noProfile = user(tenant, "GV chua co ho so");
        profile(tenant, regular, "REGULAR");
        profile(tenant, visiting, "VISITING");
        profile(id(), noProfile, "VISITING"); // another tenant's profile says nothing here
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        String batchB = batch(tenant, schoolB, "PUBLISHED", "HK1 B");
        publishedEvent("2026-10-05", regular, visiting);
        publishedEvent("2026-10-06", visiting, null);
        publishedEvent("2026-10-07", noProfile, null);
        event(tenant, batchB, schoolB, classB, subject, "PUBLISHED", at("2026-10-08", "08:00"), 1, visiting, null, null);

        SchoolScope all = SchoolScope.TENANT;
        SchoolScope both = new SchoolScope(Set.of(school, schoolB)); // two schools take the expanded path
        for (SchoolScope scope : List.of(all, both)) {
            for (String q : new String[] {null, "tin"}) {
                assertThat(teachers(scope, "MAIN", null, null, "VISITING", q)).containsExactly(visiting, visiting);
                assertThat(teachers(scope, "MAIN", null, null, "REGULAR", q)).containsExactly(regular, noProfile);
                assertThat(teachers(scope, "MAIN", null, null, null, q)).containsExactly(regular, visiting, noProfile, visiting);
            }
        }
        assertThat(teachers(all, "ASSISTANT", null, null, "VISITING", null)).containsExactly(visiting);
        assertThat(teachers(all, "ASSISTANT", null, null, "REGULAR", null)).isEmpty();
        assertThat(teachers(all, "MAIN", schoolB, null, "VISITING", null)).containsExactly(visiting);
        assertThat(teachers(all, "MAIN", null, visiting, "REGULAR", null)).isEmpty();
        assertThat(teachers(all, "MAIN", null, visiting, "VISITING", "tin")).containsExactly(visiting, visiting);
        // the total survives a page past the end
        assertThat(hours.periods(tenant, all, "MAIN", OCT.atDay(1), OCT.atEndOfMonth(), null, null, "VISITING", null, 5).total())
                .isEqualTo(2);
        assertThat(codeOf(() -> teachers(all, "MAIN", null, null, "PART_TIME", null))).isEqualTo("INVALID_TEACHER_TYPE");
    }

    /** Ticket 555: the export narrowed by teacher type, in closed months (snapshot) as in open ones. */
    @Test
    void theTeacherTypeNarrowsTheExportInOpenAndClosedMonths() {
        tenant = id();
        school = school(tenant, "THCS A");
        String schoolB = school(tenant, "THCS B");
        classId = classroom(tenant, school, "6A1");
        String classB = classroom(tenant, schoolB, "7B1");
        subject = subject(tenant, "Tin hoc");
        String regular = user(tenant, "GV co huu");
        String visiting = user(tenant, "GV thinh giang");
        String noProfile = user(tenant, "GV chua co ho so");
        profile(tenant, regular, "REGULAR");
        profile(tenant, visiting, "VISITING");
        profile(id(), noProfile, "VISITING"); // another tenant's profile says nothing here
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        String batchB = batch(tenant, schoolB, "PUBLISHED", "HK1 B");
        // September (regular only) and October are closed, November is open
        publishedEvent("2026-09-08", regular, null);
        publishedEvent("2026-10-05", regular, visiting);
        publishedEvent("2026-10-07", noProfile, null);
        event(tenant, batchB, schoolB, classB, subject, "PUBLISHED", at("2026-10-08", "08:00"), 1, visiting, null, null);
        publishedEvent("2026-11-03", visiting, regular);
        publishedEvent("2026-11-04", noProfile, null);
        YearMonth sep = YearMonth.of(2026, 9);
        months.confirm(tenant, regular, sep, new ConfirmTeachingCommand(1, 0, 0));
        months.close(tenant, "hr", sep, true);
        months.confirm(tenant, regular, OCT, new ConfirmTeachingCommand(1, 0, 0));
        months.confirm(tenant, noProfile, OCT, new ConfirmTeachingCommand(1, 0, 0));
        months.confirm(tenant, visiting, OCT, new ConfirmTeachingCommand(1, 1, 0));
        months.close(tenant, "hr", OCT, true);

        SchoolScope all = SchoolScope.TENANT;
        TeachingExport unfiltered = hours.export(tenant, all, 2026, null, null, null);
        assertThat(unfiltered).usingRecursiveComparison().isEqualTo(hours.export(tenant, 2026));
        assertThat(hours.export(tenant, all, 2026, null, null, "")).usingRecursiveComparison().isEqualTo(unfiltered);

        TeachingExport v = hours.export(tenant, all, 2026, null, null, "visiting");
        assertThat(v.mainPeriods()).extracting(r -> r.teacherId()).containsExactly(visiting, visiting);
        assertThat(v.assistantPeriods()).extracting(r -> r.teacherId()).containsExactly(visiting);
        assertThat(v.mainMonths()).extracting(m -> m.month(), m -> m.status(), m -> m.teacherCount(), m -> m.confirmedCount())
                .containsExactly(tuple("2026-10", "CLOSED", 1, 1), tuple("2026-11", "COLLECTING", 1, 0));
        assertThat(cells(v.assistantMonths())).containsExactly(tuple("2026-10", visiting, 1));
        TeachingExport r = hours.export(tenant, all, 2026, null, null, "REGULAR");
        assertThat(r.mainMonths()).extracting(m -> m.month(), m -> m.teacherCount(), m -> m.confirmedCount())
                .containsExactly(tuple("2026-09", 1, 1), tuple("2026-10", 2, 2), tuple("2026-11", 2, 0));
        assertThat(cells(r.assistantMonths())).containsExactly(tuple("2026-11", regular, 1));

        assertSplit(unfiltered, r, v);
        SchoolScope onlyB = new SchoolScope(Set.of(schoolB));
        for (SchoolScope scope : List.of(all, onlyB)) {
            for (String schoolId : new String[] {null, schoolB}) {
                for (Integer month : new Integer[] {null, 9, 10, 11}) {
                    assertSplit(hours.export(tenant, scope, 2026, schoolId, month, null),
                            hours.export(tenant, scope, 2026, schoolId, month, "REGULAR"),
                            hours.export(tenant, scope, 2026, schoolId, month, "VISITING"));
                }
            }
        }
        assertThat(cells(hours.export(tenant, onlyB, 2026, null, 10, "VISITING").mainMonths()))
                .containsExactly(tuple("2026-10", visiting, 1));
        assertThat(hours.export(tenant, onlyB, 2026, null, 10, "REGULAR").mainPeriods()).isEmpty();
        assertThat(hours.export(tenant, all, 2026, null, 9, "VISITING").mainMonths()).isEmpty(); // closed, nobody of the type
        assertThat(codeOf(() -> hours.export(tenant, all, 2026, null, null, "PART_TIME"))).isEqualTo("INVALID_TEACHER_TYPE");
    }

    /** REGULAR rows plus VISITING rows are the unfiltered rows, for both roles, periods and month totals. */
    private static void assertSplit(TeachingExport both, TeachingExport regular, TeachingExport visiting) {
        assertThat(Stream.concat(regular.mainPeriods().stream(), visiting.mainPeriods().stream()).toList())
                .containsExactlyInAnyOrderElementsOf(both.mainPeriods());
        assertThat(Stream.concat(regular.assistantPeriods().stream(), visiting.assistantPeriods().stream()).toList())
                .containsExactlyInAnyOrderElementsOf(both.assistantPeriods());
        assertThat(Stream.concat(cells(regular.mainMonths()).stream(), cells(visiting.mainMonths()).stream()).toList())
                .containsExactlyInAnyOrderElementsOf(cells(both.mainMonths()));
        assertThat(Stream.concat(cells(regular.assistantMonths()).stream(), cells(visiting.assistantMonths()).stream()).toList())
                .containsExactlyInAnyOrderElementsOf(cells(both.assistantMonths()));
    }

    private static List<org.assertj.core.groups.Tuple> cells(List<TeachingMonthSheet> sheets) {
        return sheets.stream().flatMap(m -> m.rows().stream().map(r -> tuple(m.month(), r.teacherId(), r.total()))).toList();
    }

    private List<String> teachers(SchoolScope scope, String role, String schoolId, String teacherId, String type, String q) {
        var page = hours.periods(tenant, scope, role, OCT.atDay(1), OCT.atEndOfMonth(), schoolId, teacherId, type, q, 0);
        assertThat(page.total()).isEqualTo(page.rows().size());
        return page.rows().stream().map(r -> r.teacherId()).toList();
    }

    private void profile(String owner, String userId, String type) {
        write("insert into employee_profiles (id, tenant_id, user_id, employee_code, teacher_type) values (?, ?, ?, ?, ?)",
                id(), owner, userId, id(), type);
    }

    /** The teacher's own view carries ids, so it must never carry another person's, also for a class with two adults. */
    @Test
    void theTeachersOwnRowsCarryOnlyTheCallersId() {
        seedOneClass();
        assistant = user(tenant, "GV hai");
        publishedEvent("2026-10-06", main, assistant); // both on one class
        publishedEvent("2026-10-07", assistant, main); // roles swapped

        for (String caller : List.of(main, assistant)) {
            for (String role : List.of("MAIN", "ASSISTANT")) {
                assertThat(hours.myPeriods(tenant, caller, OCT, role, 0).rows())
                        .extracting(r -> r.teacherId()).containsExactly(caller);
            }
        }
    }

    /** A bulk import may store no session, or any text: the template slot of the stored period says which half-day. */
    @Test
    void anEventWithoutAKnownSessionTakesTheSessionOfItsPeriodsSlot() {
        seedOneClass();
        template(tenant, true, 5);
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-06", "14:00"), 7, main, null, null);
        session(event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-07", "14:00"), 7, main, null, null), "CHIEU");
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-08", "07:15"), 1, main, null, null);
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-09", "07:15"), 11, main, null, null); // no such slot

        assertThat(hours.periods(tenant, "MAIN", OCT.atDay(1), OCT.atEndOfMonth(), null, null, null, 0).rows())
                .extracting(r -> r.periodNo(), r -> r.sessionPeriod())
                .containsExactly(tuple(7, 2), tuple(7, 2), tuple(1, 1), tuple(11, 11));
        assertThat(hours.export(tenant, 2026).mainPeriods()).extracting(r -> r.sessionPeriod()).containsExactly(2, 2, 1, 11);
    }

    /** The batch's table, else the school's on the event date, else the default; never another tenant's table. */
    @Test
    void theSessionPeriodFollowsTheTableThatAppliesToTheEvent() {
        seedOneClass();
        String ownTable = batch(tenant, school, "PUBLISHED", "HK1 bis");
        String standard = template(tenant, true, 5);
        String shortMorning = template(tenant, false, 4);
        write("update teaching_schedule_batches set period_template_id = ? where id = ?", standard, ownTable);
        String assign = "insert into school_period_templates (school_id, template_id, tenant_id, effective_from)"
                + " values (?, ?, ?, ?::date)";
        write(assign, school, template(id(), false, 2), tenant, "2026-01-01"); // corrupt: another tenant's table
        write(assign, school, shortMorning, tenant, "2026-10-08");
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-07", "14:00"), 7, main, null, null);
        String twoPeriods = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-10-08", "14:00"), 7, main, null, null);
        write("update teaching_schedule_events set period_count = 2 where id = ?", twoPeriods);
        event(tenant, ownTable, school, classId, subject, "PUBLISHED", at("2026-10-09", "14:00"), 7, main, null, null);

        assertThat(hours.periods(tenant, "MAIN", OCT.atDay(1), OCT.atEndOfMonth(), null, null, null, 0).rows())
                .extracting(r -> r.periodNo(), r -> r.sessionPeriod())
                .containsExactly(tuple(7, 2), tuple(7, 3), tuple(8, 4), tuple(7, 2));
        assertThat(hours.export(tenant, 2026).mainPeriods()).extracting(r -> r.sessionPeriod()).containsExactly(2, 3, 4, 2);
    }

    /** A new tenant with one school, class, subject, main teacher and published batch. */
    private void seedOneClass() {
        tenant = id();
        school = school(tenant, "THCS A");
        classId = classroom(tenant, school, "6A1");
        subject = subject(tenant, "Tin hoc");
        main = user(tenant, "GV mot");
        batch = batch(tenant, school, "PUBLISHED", "HK1");
    }

    /** Morning periods 1..{@code morning}, afternoon the rest up to 10. */
    private String template(String owner, boolean isDefault, int morning) {
        String template = id();
        write("insert into teaching_period_templates (id, tenant_id, name, periods_per_day, is_default)"
                + " values (?, ?, ?, 10, ?)", template, owner, template, isDefault);
        for (int p = 1; p <= 10; p++) {
            write("insert into teaching_period_template_slots (template_id, period_no, session) values (?, ?, ?)",
                    template, p, p <= morning ? "MORNING" : "AFTERNOON");
        }
        return template;
    }

    private void session(String eventId, String session) {
        write("update teaching_schedule_events set session = ? where id = ?", session, eventId);
    }

    @Test
    void twoAdminsClosingTheSameMonthTogetherFreezeItOnce() throws Exception {
        tenant = id();
        school = school(tenant, "THCS Nguyen Du");
        classId = classroom(tenant, school, "6A6");
        subject = subject(tenant, "Tin hoc");
        main = user(tenant, "Nguyen Quoc Vuong");
        batch = batch(tenant, school, "PUBLISHED", "HK1");
        publishedEvent("2026-10-06", main, null);
        months.confirm(tenant, main, OCT, new ConfirmTeachingCommand(1, 0, 0));

        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var calls = java.util.stream.IntStream.range(0, 2).mapToObj(i -> pool.submit(() -> {
                start.await();
                months.close(tenant, "hr" + i, OCT, true);
                return null;
            })).toList();
            start.countDown();
            for (var call : calls) call.get(30, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject("select count(*) from tk_teaching_month_lines where tenant_id = ? and month = '2026-10'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ? and action = 'CLOSE_TEACHING_MONTH'",
                Integer.class, tenant)).isEqualTo(1);
    }

    /** The merged timesheet exists so its "Tiết dạy" equals this screen; the per-school day rows never did. */
    @Test
    void theMergedTimesheetCountsTheSamePeriodsAsTheMonthlyTable() {
        tenant = id();
        YearMonth nov = YearMonth.of(2026, 11);
        String schoolA = school(tenant, "THCS A");
        String schoolB = school(tenant, "THCS B");
        subject = subject(tenant, "Tin hoc");
        String classA = classroom(tenant, schoolA, "6A1");
        String classB = classroom(tenant, schoolB, "7B1");
        String batchA = batch(tenant, schoolA, "PUBLISHED", "A");
        String batchB = batch(tenant, schoolB, "PUBLISHED", "B");
        main = instructor(tenant, "Nguyen Quoc Vuong", schoolA);
        String other = instructor(tenant, "Tran Thi B", schoolB);
        for (String day : List.of("2026-11-03", "2026-11-04", "2026-11-25")) { // 25/11 is after today: still counted
            event(tenant, batchA, schoolA, classA, subject, "PUBLISHED", at(day, "08:00"), 1, main, null, null);
        }
        event(tenant, batchB, schoolB, classB, subject, "PUBLISHED", at("2026-11-05", "08:00"), 1, main, null, null);
        event(tenant, batchB, schoolB, classB, subject, "PUBLISHED", at("2026-11-06", "08:00"), 1, other, main, null);
        write("insert into tk_days (id, tenant_id, school_id, user_id, work_date, status, work_units, late_minutes,"
                + " deduct_minutes, periods) values (?, ?, ?, ?, date '2026-11-03', 'FULL', 1.0, 0, 0, 1)", id(), tenant, schoolA, main);

        TimesheetAll all = sheets.all(tenant, SchoolScope.TENANT, "2026-11", null, null);
        TimesheetAllRow row = all.rows().stream().filter(r -> r.userId().equals(main)).findFirst().orElseThrow();
        assertThat(row.periods()).isEqualTo(4).isEqualTo(monthlyTotal(hours.monthSheet(tenant, nov, "MAIN"), main));
        assertThat(row.assistantPeriods()).isEqualTo(1).isEqualTo(monthlyTotal(hours.monthSheet(tenant, nov, "ASSISTANT"), main));
        assertThat(row.work()).isEqualByComparingTo("1.0");
        assertThat(row.schools()).extracting(p -> p.schoolId(), p -> p.periods(), p -> p.assistantPeriods())
                .containsExactlyInAnyOrder(tuple(schoolA, 3, 0), tuple(schoolB, 1, 1));
        assertThat(all.schools()).extracting(s -> s.schoolId(), s -> s.stage(), s -> s.people())
                .containsExactlyInAnyOrder(tuple(schoolA, PeriodStage.COLLECT, 1), tuple(schoolB, PeriodStage.COLLECT, 2));

        // a caller of school B alone sees only B, and still the number the teaching screen gives that caller
        SchoolScope onlyB = new SchoolScope(Set.of(schoolB));
        TimesheetAll scoped = sheets.all(tenant, onlyB, "2026-11", null, null);
        assertThat(scoped.schools()).extracting(s -> s.schoolId()).containsExactly(schoolB);
        TimesheetAllRow mine = scoped.rows().stream().filter(r -> r.userId().equals(main)).findFirst().orElseThrow();
        assertThat(mine.periods()).isEqualTo(1).isEqualTo(monthlyTotal(hours.monthSheet(tenant, onlyB, nov, "MAIN", null), main));
        assertThat(mine.work()).isEqualByComparingTo("0.0"); // the day row belongs to school A
        assertThat(mine.schools()).extracting(p -> p.schoolId()).containsExactly(schoolB);
    }

    private static int monthlyTotal(com.erg.ergspringboot.timekeeping.TeachingViews.TeachingMonthSheet sheet, String teacher) {
        return sheet.rows().stream().filter(r -> r.teacherId().equals(teacher)).mapToInt(r -> r.total()).sum();
    }
}
