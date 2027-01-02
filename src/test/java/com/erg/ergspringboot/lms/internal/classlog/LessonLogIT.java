package com.erg.ergspringboot.lms.internal.classlog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.calendar.TeachingScheduleITBase;
import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogCommandUseCase.AttendanceMark;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogClassYear;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogPeriod;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeek;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * CBG B3-B5 on a real database: the board's class 6A6 (PPCT 10/11, taught 8/9), absentees from per-period attendance,
 * confirming the week, edits after confirmation and the closed-month freeze. Clock: Thu 12/11/2026 08:00 Vietnam.
 */
class LessonLogIT extends TeachingScheduleITBase {

    private static final String MONDAY = "2026-11-09";

    @Autowired LessonLogQueryUseCase queries;
    @Autowired LessonLogCommandUseCase commands;

    private String tenant;
    private String teacher;
    private String classId;
    private String schoolId;
    private String curriculumSubject;
    private String curriculumLevel;
    private String mondayFirst;
    private String mondaySecond;
    private String friday;
    private String minh;
    private String khoa;

    private void setUp() {
        tenant = id();
        String school = school(tenant, "THCS Nguyen Du");
        classId = classroom(tenant, school, "6A6");
        schoolId = school;
        String subject = subject(tenant, "Tin hoc");
        curriculumSubject = subject;
        teacher = user(tenant, "Nguyen Quoc Vuong");
        String level = id();
        curriculumLevel = level;
        write("insert into curriculum_levels (id, tenant_id, subject_id, code, name, created_at, updated_at)"
                + " values (?, ?, ?, 'l1', 'Level 1', now(), now())", level, tenant, subject);
        String program = id();
        write("insert into curriculum_programs (id, tenant_id, subject_id, level_id, academic_year, name, status)"
                + " values (?, ?, ?, ?, '2026-2027', 'KCT', 'published')", program, tenant, subject, level);
        for (int period = 1; period <= 20; period++) {
            String title = period == 8 ? "Bai 5" : period == 9 ? "Bai 6" : "KCT " + period;
            write("insert into curriculum_program_rows (id, tenant_id, program_id, topic, period, title, sort_order)"
                    + " values (?, ?, ?, 'Chu de', ?, ?, ?)", id(), tenant, program, period, title, period);
        }
        write("insert into curriculum_teaching_plan_settings (id, tenant_id, school_id, subject_id, academic_year, start_date)"
                + " values (?, ?, ?, ?, '2026-2027', date '2026-11-02')", id(), tenant, school, subject);

        String batch = batch(tenant, school, "PUBLISHED", "HK1");
        // nine periods in the first plan week, so Monday's two periods are PPCT 10 and 11
        String[] firstWeek = {"02", "02", "03", "03", "04", "04", "05", "05", "06"};
        for (int i = 0; i < firstWeek.length; i++) {
            event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-" + firstWeek[i], i % 2 == 0 ? "08:00" : "09:00"),
                    1 + i % 2, teacher, null, null);
        }
        mondayFirst = event(tenant, batch, school, classId, subject, "PUBLISHED", at(MONDAY, "08:00"), 1, teacher, null, null);
        mondaySecond = event(tenant, batch, school, classId, subject, "PUBLISHED", at(MONDAY, "09:00"), 2, teacher, null, null);
        friday = event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-13", "08:00"), 1, teacher, null, null);
        write("update teaching_schedule_events set level_id = ? where tenant_id = ?", level, tenant);

        minh = student("Nguyen Van Minh", school);
        khoa = student("Tran Khoa", school);
    }

    private String student(String name, String school) {
        String sid = id().substring(0, 24);
        write("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, full_name)"
                + " values (?, now(), now(), ?, ?, ?, ?)", sid, tenant, school, classId, name);
        return sid;
    }

    @Test
    void aPeriodCoversSeveralLessonsTheWeekCountsFromTheYearStartAndABackfilledPeriodIsNotOwed() {
        setUp();

        // several lessons in one period; an entry from before this column (no further lessons) reads as one lesson
        LessonLogPeriod saved = commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 8, List.of(10, 9), null, 0);
        assertThat(saved.extraPeriods()).containsExactly(9, 10);
        assertThat(saved.lessonTitle()).isEqualTo("Bai 5; Bai 6; KCT 10");
        LessonLogPeriod reread = queries.teacherDayPeriods(tenant, teacher, MONDAY).get(0);
        assertThat(reread.extraPeriods()).containsExactly(9, 10);
        assertThat(reread.lessonTitle()).isEqualTo("Bai 5; Bai 6; KCT 10");
        assertThat(queries.teacherDayPeriods(tenant, teacher, MONDAY).get(1).extraPeriods()).isEmpty();

        // no academic year entered: 1 September; with one, its first day decides week 1 for the teacher and the class book
        assertThat(queries.teacherWeek(tenant, teacher, MONDAY, null, null).weekNo()).isEqualTo(11);
        write("insert into school_academic_years (id, tenant_id, school_id, start_year, end_year, status, starts_on)"
                + " values (?, ?, ?, 2026, 2027, 'CURRENT', date '2026-09-07')", id(), tenant, schoolId);
        assertThat(queries.teacherWeek(tenant, teacher, MONDAY, null, null).weekNo()).isEqualTo(10);
        assertThat(queries.classWeek(tenant, classId, MONDAY).weekNo()).isEqualTo(10);
        assertThat(queries.weekNo(tenant, schoolId, "2026-09-07")).isEqualTo(1);

        // the second Monday period reached the timetable only after its day: not owed, and confirming it is not late
        write("update teaching_schedule_events set created_at = start_at + interval '2 days' where id = ?", mondaySecond);
        LessonLogWeek week = queries.teacherWeek(tenant, teacher, MONDAY, null, null);
        assertThat(week.days().get(0).periods()).extracting(LessonLogPeriod::backfilled).containsExactly(false, true);
        assertThat(week.stats().taught()).isEqualTo(1);
        assertThat(week.stats().pending()).isEqualTo(1);
        commands.confirmWeek(tenant, teacher, MONDAY);
        assertThat(queries.teacherWeek(tenant, teacher, MONDAY, null, null).days().get(0).periods())
                .extracting(LessonLogPeriod::late).containsExactly(true, false);
    }

    private void year(String school, String startsOn) {
        write("insert into school_academic_years (id, tenant_id, school_id, start_year, end_year, status, starts_on)"
                + " values (?, ?, ?, 2026, 2027, 'CURRENT', cast(? as date))", id(), tenant, school, startsOn);
    }

    @Test
    void withoutASchoolTheWeekCountsFromTheDayMostSchoolsShare() {
        setUp();
        year(schoolId, "2026-09-07");
        year(school(tenant, "THCS B"), "2026-09-07");
        String late = school(tenant, "THCS C");
        year(late, "2026-10-05");

        assertThat(queries.weekNo(tenant, null, MONDAY)).as("the one late school does not decide").isEqualTo(10);
        assertThat(queries.weekNo(tenant, late, MONDAY)).isEqualTo(6);
    }

    @Test
    void ppctCountsFromTheSchoolYearWhenTheSubjectHasNoPlanDateOfItsOwn() {
        setUp();
        write("delete from curriculum_teaching_plan_settings where tenant_id = ?", tenant);
        assertThat(queries.teacherDayPeriods(tenant, teacher, MONDAY).get(0).ppctPeriod())
                .as("nine weeks of nine periods from 1 September, held at the end of the KCT").isEqualTo(20);

        year(schoolId, "2026-10-24"); // a Saturday: one week of nine periods before the timetable
        assertThat(queries.teacherDayPeriods(tenant, teacher, MONDAY)).extracting(LessonLogPeriod::ppctPeriod).containsExactly(19, 20);
        assertThat(queries.weekNo(tenant, schoolId, "2026-10-26")).isEqualTo(1);
        assertThat(queries.weekNo(tenant, schoolId, "2026-10-19")).isZero();
    }

    /** Owner 02/01/2027: a new way of counting moves the periods still open, never a confirmed one or a lesson the teacher picked. */
    @Test
    void whenThePlanMovesOnlyOpenPeriodsFollowIt() {
        setUp();
        commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 10, null, "chi nhan xet", 0);
        write("update curriculum_teaching_plan_settings set start_date = date '2026-10-26' where tenant_id = ?", tenant);

        LessonLogPeriod open = queries.teacherDayPeriods(tenant, teacher, MONDAY).get(0);
        assertThat(open.ppctPeriod()).isEqualTo(19);
        assertThat(open.actualPeriod()).isEqualTo(19);
        assertThat(open.lessonTitle()).isEqualTo("KCT 19");
        LessonLogPeriod same = commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 19, null, "chi nhan xet", open.version());
        assertThat(same.actualPeriod()).isEqualTo(19);
        assertThat(same.version()).isEqualTo(queries.teacherDayPeriods(tenant, teacher, MONDAY).get(0).version());

        commands.update(tenant, teacher, mondaySecond, MONDAY, 2, 8, null, null, null);
        commands.confirmWeek(tenant, teacher, MONDAY);
        write("update curriculum_teaching_plan_settings set start_date = date '2026-11-02' where tenant_id = ?", tenant);
        assertThat(queries.teacherDayPeriods(tenant, teacher, MONDAY)).extracting(p -> p.ppctPeriod() + "/" + p.actualPeriod())
                .containsExactly("19/19", "20/8");
    }

    private String codeOf(Runnable action) {
        return ((ApiException) org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, action::run)).getCode();
    }

    @Test
    void theWeekShowsPpctLagAbsenteesLateConfirmationAndTheClosedMonthFreeze() {
        setUp();

        LessonLogWeek fresh = queries.teacherWeek(tenant, teacher, MONDAY, null, null);
        LessonLogPeriod first = fresh.days().get(0).periods().get(0);
        assertThat(fresh.days()).hasSize(5);
        assertThat(first.curriculumPeriodCount()).isEqualTo(20);
        assertThat(first.ppctPeriod()).isEqualTo(10);
        assertThat(first.actualPeriod()).isEqualTo(10);
        assertThat(first.status()).isEqualTo("PENDING");
        assertThat(first.happened()).isTrue();
        assertThat(fresh.days().get(4).periods().get(0).happened()).isFalse();
        assertThat(fresh.stats().taught()).isEqualTo(2);
        assertThat(fresh.lagChip()).isNull();

        // B5: attendance of period 1 and the log of that period in one call
        LessonLogPeriod saved = commands.saveAttendanceAndLog(tenant, teacher, mondayFirst, MONDAY, 1,
                List.of(new AttendanceMark(minh, "ABSENT"), new AttendanceMark(khoa, "EXCUSED")), 8, null, "Hoc sinh tap trung", 0);
        assertThat(saved.actualPeriod()).isEqualTo(8);
        assertThat(saved.lessonTitle()).isEqualTo("Bai 5");
        assertThat(saved.version()).isZero();
        assertThat(saved.absentees()).extracting(a -> a.shortName() + (a.excused() ? "(P)" : "(K)"))
                .containsExactlyInAnyOrder("Minh(K)", "Khoa(P)");

        commands.update(tenant, teacher, mondaySecond, MONDAY, 2, 9, null, null, 0);
        LessonLogWeek lagging = queries.teacherWeek(tenant, teacher, MONDAY, null, null);
        assertThat(lagging.lagChip().lag()).isEqualTo(2);
        assertThat(lagging.lagChip().className()).isEqualTo("6A6");
        assertThat(lagging.days().get(0).periods()).extracting(LessonLogPeriod::lessonTitle).containsExactly("Bai 5", "Bai 6");
        assertThat(queries.classWeek(tenant, classId, MONDAY).days().get(0).periods()).hasSize(2);
        assertThat(queries.classWeek(tenant, classId, MONDAY).days().get(0).periods().get(0).subjectId()).isNotBlank();
        assertThat(queries.teacherDayPeriods(tenant, teacher, MONDAY)).hasSize(2);

        // B4: another teacher cannot write, a stale version is refused
        assertThat(codeOf(() -> commands.update(tenant, user(tenant, "Other"), mondayFirst, MONDAY, 1, 8, null, null, null)))
                .isEqualTo("NOT_TEACHER_OF_PERIOD");
        assertThat(codeOf(() -> commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 7, null, null, 5))).isEqualTo("STALE_VERSION");

        // confirming the week: Monday's periods were taught on Thursday, so they are late; Friday has not happened
        var stats = commands.confirmWeek(tenant, teacher, MONDAY);
        assertThat(stats.confirmed()).isEqualTo(2);
        assertThat(stats.pending()).isZero();
        LessonLogPeriod confirmed = queries.teacherWeek(tenant, teacher, MONDAY, null, "CONFIRMED").days().get(0).periods().get(0);
        assertThat(confirmed.late()).isTrue();

        // editing after confirmation keeps it confirmed and writes the log
        LessonLogPeriod edited = commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 9, null, "Sua", confirmed.version());
        assertThat(edited.status()).isEqualTo("CONFIRMED");
        var changes = queries.changes(tenant, teacher, MONDAY, null);
        assertThat(changes).extracting(c -> c.field() + ":" + c.oldValue() + ">" + c.newValue())
                .contains("actualPeriod:8>9", "comment:Hoc sinh tap trung>Sua");
        assertThat(changes.get(0).actorName()).isEqualTo("Nguyen Quoc Vuong");

        // a closed month freezes the log
        write("insert into tk_teaching_months (id, tenant_id, month, status, version) values (?, ?, '2026-11', 'CLOSED', 0)", id(), tenant);
        assertThat(codeOf(() -> commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 8, null, null, null))).isEqualTo("MONTH_CLOSED");
        assertThat(friday).isNotNull();
    }

    @Test
    void aTimetableSubjectWithoutAProgramReadsTheKctOfTheSubjectAllocatedToTheClass() {
        setUp();
        String other = subject(tenant, "Tieng Anh");
        year(schoolId, "2026-11-02"); // the other subject has no plan date of its own
        write("update teaching_schedule_events set subject_id = ?, level_id = null where tenant_id = ?", other, tenant);

        assertThat(queries.teacherWeek(tenant, teacher, MONDAY, null, null).days().get(0).periods().get(0).lessonTitle()).isNull();

        String allocation = id();
        write("insert into curriculum_class_subject_allocations (id, tenant_id, school_id, academic_year, academic_class_id, subject_id, version, created_at, updated_at)"
                + " values (?, ?, ?, '2026-2027', ?, ?, 1, now(), now())", allocation, tenant, schoolId, classId, curriculumSubject);
        // Each level is its own KCT: an allocation without a level names none, so no level is guessed.
        assertThat(queries.teacherWeek(tenant, teacher, MONDAY, null, null).days().get(0).periods().get(0).lessonTitle()).isNull();

        write("update curriculum_class_subject_allocations set level_id = ? where id = ?", curriculumLevel, allocation);
        LessonLogPeriod first = queries.teacherWeek(tenant, teacher, MONDAY, null, null).days().get(0).periods().get(0);
        assertThat(first.curriculumPeriodCount()).as("kct size").isEqualTo(20);
        assertThat(first.actualPeriod()).as("actual").isEqualTo(10);
        assertThat(first.lessonTitle()).isEqualTo("KCT 10");
        assertThat(first.subjectName()).as("shown as the allocated subject").isEqualTo("Tin hoc");
    }

    @Test
    void aPeriodThatHasNotBegunTakesNeitherLogNorAttendance() {
        setUp();

        assertThat(codeOf(() -> commands.update(tenant, teacher, friday, "2026-11-13", 1, 8, null, "x", null)))
                .isEqualTo("PERIOD_NOT_HAPPENED");
        assertThat(codeOf(() -> commands.saveAttendanceAndLog(tenant, teacher, friday, "2026-11-13", 1,
                List.of(new AttendanceMark("student-1", "ABSENT")), 8, null, "x", null)))
                .isEqualTo("PERIOD_NOT_HAPPENED");
    }

    private LessonLogPeriod attend(String eventId, String day, int periodNo, String minhStatus, String khoaStatus) {
        return commands.saveAttendanceAndLog(tenant, teacher, eventId, day, periodNo,
                List.of(new AttendanceMark(minh, minhStatus), new AttendanceMark(khoa, khoaStatus)), 8, null, null, null);
    }

    private String marks(String day, int periodNo) {
        return String.join(",", jdbc.queryForList("select a.status from lms_attendance_records a join lms_students s on s.id = a.student_id"
                + " where a.tenant_id = ? and a.class_id = ? and a.attendance_date = cast(? as date) and a.lesson_index = ?"
                + " order by s.full_name", String.class, tenant, classId, day, periodNo));
    }

    private String thursday(String start, int periodNo, int periods, String subject) {
        String event = event(tenant, jdbc.queryForObject("select batch_id from teaching_schedule_events where id = ?", String.class, friday),
                schoolId, classId, subject, "PUBLISHED", at("2026-11-12", start), periodNo, teacher, null, null);
        if (periods > 1) write("update teaching_schedule_events set period_count = ?, end_at = start_at + interval '90 minutes' where id = ?", periods, event);
        return event;
    }

    /** Owner 27/12/2026: one save covers the double lesson; a period that already has attendance is never overwritten. */
    @Test
    void savingTheFirstPeriodAlsoSavesTheNextOnesOfTheDoubleLessonThatHaveNoAttendance() {
        setUp();

        assertThat(attend(mondayFirst, MONDAY, 1, "ABSENT", "LATE").attendancePeriods()).containsExactly(1, 2);
        assertThat(marks(MONDAY, 1)).isEqualTo("ABSENT,LATE");
        assertThat(marks(MONDAY, 2)).as("late in period 1 is present in period 2").isEqualTo("ABSENT,PRESENT");
        assertThat(jdbc.queryForObject("select count(*) from lms_lesson_log_entries where event_id = ?", Integer.class, mondaySecond))
                .as("the log of period 2 stays its own").isZero();

        assertThat(attend(mondayFirst, MONDAY, 1, "PRESENT", "PRESENT").attendancePeriods()).containsExactly(1);
        assertThat(marks(MONDAY, 2)).isEqualTo("ABSENT,PRESENT");
        assertThat(attend(mondaySecond, MONDAY, 2, "ABSENT", "ABSENT").attendancePeriods()).containsExactly(2);
        assertThat(marks(MONDAY, 1)).as("an earlier period is never touched").isEqualTo("PRESENT,PRESENT");
    }

    @Test
    void anotherSubjectBetweenOrAnotherClassStopsTheCopy() {
        setUp();
        String subject = jdbc.queryForObject("select subject_id from teaching_schedule_events where id = ?", String.class, friday);
        String first = thursday("07:00", 1, 1, subject);
        thursday("07:45", 2, 1, subject(tenant, "Toan"));
        thursday("08:30", 3, 1, subject);

        assertThat(attend(first, "2026-11-12", 1, "ABSENT", "PRESENT").attendancePeriods()).containsExactly(1);
        assertThat(marks("2026-11-12", 2)).isEmpty();
        assertThat(marks("2026-11-12", 3)).isEmpty();

        write("update teaching_schedule_events set academic_class_id = ? where id = ?", classroom(tenant, schoolId, "6A7"), mondaySecond);
        assertThat(attend(mondayFirst, MONDAY, 1, "ABSENT", "PRESENT").attendancePeriods()).containsExactly(1);
        assertThat(marks(MONDAY, 2)).isEmpty();
    }

    /** #209: at 08:00 the second period (08:15) has not begun, its attendance opens with the first one (07:30). */
    @Test
    void attendanceOfTheWholeDoubleLessonOpensWithItsFirstPeriod() {
        setUp();
        String subject = jdbc.queryForObject("select subject_id from teaching_schedule_events where id = ?", String.class, friday);
        String block = thursday("07:30", 1, 2, subject);

        assertThat(attend(block, "2026-11-12", 2, "ABSENT", "PRESENT").attendancePeriods()).containsExactly(2);
        assertThat(attend(block, "2026-11-12", 1, "PRESENT", "PRESENT").attendancePeriods()).containsExactly(1);
        assertThat(marks("2026-11-12", 2)).isEqualTo("ABSENT,PRESENT");
    }

    @Test
    void aWeekWithOnlyPeriodsStillToComeOrNoPeriodsIsANoOp() {
        setUp();
        String school = jdbc.queryForObject("select school_id from teaching_schedule_events where id = ?", String.class, friday);
        String subject = jdbc.queryForObject("select subject_id from teaching_schedule_events where id = ?", String.class, friday);
        String batch = jdbc.queryForObject("select batch_id from teaching_schedule_events where id = ?", String.class, friday);
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-16", "08:00"), 1, teacher, null, null);

        assertThat(commands.confirmWeek(tenant, teacher, "2026-11-16").confirmed()).isZero();
        assertThat(commands.confirmWeek(tenant, teacher, "2026-11-23").confirmed()).isZero();
        assertThat(codeOf(() -> commands.confirmWeek(tenant, teacher, "2026-11-11"))).isEqualTo("BAD_REQUEST");
    }

    @Test
    void anotherTeacherOrAHeadReadsTheWholeClassLogButOnlyTheOwnerWritesItsPeriods() {
        setUp();
        commands.update(tenant, teacher, mondayFirst, MONDAY, 1, 8, null, "Ghi chu cua co giao", 0);
        String head = user(tenant, "To truong chuyen mon");

        LessonLogPeriod seenByHead = queries.classWeek(tenant, classId, MONDAY).days().get(0).periods().get(0);
        assertThat(seenByHead.comment()).isEqualTo("Ghi chu cua co giao");
        assertThat(seenByHead.teacherName()).isEqualTo("Nguyen Quoc Vuong");
        assertThat(codeOf(() -> commands.update(tenant, head, mondayFirst, MONDAY, 1, 9, null, "Sua ho", null)))
                .isEqualTo("NOT_TEACHER_OF_PERIOD");
        assertThat(queries.classWeek(tenant, classId, MONDAY).days().get(0).periods().get(0).comment())
                .isEqualTo("Ghi chu cua co giao");
    }
    @Test
    void theClassYearReturnsEveryPeriodOfTheSchoolYearWithItsAbsentees() {
        setUp();
        commands.saveAttendanceAndLog(tenant, teacher, mondayFirst, MONDAY, 1,
                List.of(new AttendanceMark(minh, "ABSENT"), new AttendanceMark(khoa, "EXCUSED")), 8, null, null, 0);

        // no academic year entered: 1 September to 31 August
        LessonLogClassYear year = queries.classYear(tenant, classId, MONDAY, null);
        assertThat(year.from()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(year.to()).isEqualTo(LocalDate.of(2027, 8, 31));
        assertThat(year.periods()).hasSize(12);
        assertThat(year.periods()).flatExtracting(LessonLogPeriod::absentees)
                .extracting(a -> a.shortName() + (a.excused() ? "(P)" : "(K)"))
                .as("both periods of Monday's double lesson").containsExactlyInAnyOrder("Minh(K)", "Khoa(P)", "Minh(K)", "Khoa(P)");

        // with one, its own first and last day
        write("insert into school_academic_years (id, tenant_id, school_id, start_year, end_year, status, starts_on, ends_on)"
                + " values (?, ?, ?, 2026, 2027, 'CURRENT', date '2026-09-07', date '2027-05-31')", id(), tenant, schoolId);
        LessonLogClassYear entered = queries.classYear(tenant, classId, "2027-01-20", null);
        assertThat(entered.from()).isEqualTo(LocalDate.of(2026, 9, 7));
        assertThat(entered.to()).isEqualTo(LocalDate.of(2027, 5, 31));
        assertThat(entered.periods()).hasSize(12);

        assertThat(queries.classYear(tenant, classId, MONDAY, "another-subject").periods()).isEmpty();
    }
}
