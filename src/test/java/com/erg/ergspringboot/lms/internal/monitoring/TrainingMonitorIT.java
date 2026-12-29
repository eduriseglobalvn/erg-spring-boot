package com.erg.ergspringboot.lms.internal.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.erg.ergspringboot.calendar.TeachingScheduleITBase;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorTopicCount;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorUnit;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorWeek;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.TrainingMonitor;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** On a real database. Clock: Thu 12/11/2026, so the last full week is 02/11 - 08/11 and the running week stays out. */
class TrainingMonitorIT extends TeachingScheduleITBase {

    @Autowired TrainingMonitorUseCase monitor;

    private String tenant;
    private String school;
    private String other;
    private String c6;
    private String c7;
    private String an;
    private String binh;
    private String chi;
    private String otherStudent;

    @BeforeEach
    void seed() {
        tenant = id();
        school = operational("THCS A");
        other = operational("THCS B");
        c6 = classroom(tenant, school, "6/1");
        c7 = classroom(tenant, school, "7/1");
        an = student(school, c6, "An", "ACTIVE");
        binh = student(school, c6, "Binh", "ACTIVE");
        chi = student(school, c7, "Chi", "ACTIVE");
        otherStudent = student(other, classroom(tenant, other, "8/1"), "Dung", "ACTIVE");
    }

    @Test
    void countsStudentsByTheScoreThatCountsAndLeavesTheRunningWeekOut() {
        String quiz = quiz("Bảng tính");
        String exercise = assignment(c6, quiz, "training", "2026-11-06");
        attempt(exercise, an, 40, "2026-11-04");
        attempt(exercise, an, 90, "2026-11-05"); // exercise: the best attempt counts
        attempt(exercise, binh, 45, "2026-11-07"); // after the deadline
        String test = assignment(c7, quiz, "testing", "2026-11-05");
        attempt(test, chi, 95, "2026-11-03");
        attempt(test, chi, 60, "2026-11-04"); // test: the latest one counts
        attempt(assignment(c6, quiz, "training", "2026-11-13"), an, 100, "2026-11-10"); // running week

        TrainingMonitor all = monitor.monitor(tenant, null, 4, null);

        assertThat(all.weeks()).hasSize(4);
        assertThat(all.weeks().getFirst().start()).isEqualTo(LocalDate.parse("2026-10-12"));
        assertThat(all.weeks().getLast().end()).isEqualTo(LocalDate.parse("2026-11-08"));
        MonitorUnit a = unit(all, school);
        assertThat(a.studentCount()).isEqualTo(3);
        assertThat(a.classCount()).isEqualTo(2);
        MonitorWeek week = a.weeks().getLast();
        assertThat(List.of(week.assigned(), week.done(), week.good(), week.weak())).containsExactly(3, 3, 1, 1);
        assertThat(List.of(week.tasks(), week.onTime(), week.late())).containsExactly(3, 2, 1);
        assertThat(week.scoreSum()).isCloseTo(195, within(0.001));
        assertThat(week.practiceSum()).isCloseTo(135, within(0.001));
        assertThat(week.testSum()).isCloseTo(60, within(0.001));
        assertThat(a.weeks().getFirst().assigned()).isZero();
        assertThat(all.topics()).containsExactly("Bảng tính");
        assertThat(a.topics()).containsExactly(new MonitorTopicCount(3, 3, 1, 1));
        assertThat(all.lowestClasses().getFirst().name()).isEqualTo("7/1");
        assertThat(unit(all, other).weeks().getLast().assigned()).isZero();
    }

    @Test
    void oneSchoolGivesItsClassesAndTheyAddUpToTheSchool() {
        String quiz = quiz("Mạng");
        attempt(assignment(c6, quiz, "training", "2026-11-06"), an, 80, "2026-11-04");
        attempt(assignment(c7, quiz, "training", "2026-11-06"), chi, 30, "2026-11-04");

        TrainingMonitor one = monitor.monitor(tenant, school, 4, null);

        assertThat(one.units()).extracting(MonitorUnit::name).containsExactly("6/1", "7/1");
        MonitorWeek whole = unit(monitor.monitor(tenant, null, 4, null), school).weeks().getLast();
        assertThat(one.units().stream().mapToInt(u -> u.weeks().getLast().assigned()).sum()).isEqualTo(whole.assigned()).isEqualTo(3);
        assertThat(one.units().stream().mapToInt(u -> u.weeks().getLast().done()).sum()).isEqualTo(whole.done()).isEqualTo(2);
    }

    @Test
    void attendanceLessonsAndPaceComeFromTheClassLog() {
        String subject = subject(tenant, "Tin");
        String teacher = user(tenant, "Thay Hung");
        String batch = batch(tenant, school, "PUBLISHED", "HK1");
        String first = event(tenant, batch, school, c6, subject, "PUBLISHED", at("2026-11-02", "08:00"), 1, teacher, null, null);
        event(tenant, batch, school, c6, subject, "PUBLISHED", at("2026-11-04", "08:00"), 1, teacher, null, null);
        write("insert into lms_lesson_log_entries (id, tenant_id, event_id, lesson_date, period_no, class_id, subject_id, teacher_user_id,"
                + " ppct_period, actual_period, extra_periods, status) values (?, ?, ?, date '2026-11-02', 1, ?, ?, ?, 9, 4, '5,6', 'CONFIRMED')",
                id(), tenant, first, c6, subject, teacher);
        mark(c6, subject, an, "2026-11-02", "PRESENT");
        mark(c6, subject, binh, "2026-11-02", "EXCUSED");

        MonitorUnit a = unit(monitor.monitor(tenant, null, 4, null), school);

        MonitorWeek week = a.weeks().getLast();
        assertThat(List.of(week.turns(), week.excused(), week.absent())).containsExactly(2, 1, 0);
        assertThat(List.of(week.lessons(), week.lessonsOnTime())).containsExactly(2, 1);
        assertThat(a.now().unmarkedLessons()).isEqualTo(1);
        assertThat(a.now().periodsBehind()).isEqualTo(3); // plan 9, reached 6 with the extra lessons
        assertThat(a.now().classesFarBehind()).isEqualTo(1);
        assertThat(a.now().classesWithoutWork()).isEqualTo(2);
        assertThat(monitor.monitor(tenant, null, 4, null).teachers()).singleElement().satisfies(t -> {
            assertThat(t.name()).isEqualTo("Thay Hung");
            assertThat(t.missingReports()).isEqualTo(1);
        });
    }

    @Test
    void aStudentWithTwoSignsIsListedAndOneWhoLeftOnlyCountsAsLeft() {
        String quiz = quiz("Thuật toán");
        assignment(c6, quiz, "training", "2026-10-29");
        String last = assignment(c6, quiz, "training", "2026-11-05");
        attempt(last, an, 70, "2026-11-04");
        String subject = subject(tenant, "Tin");
        mark(c6, subject, binh, "2026-11-02", "ABSENT");
        mark(c6, subject, binh, "2026-11-04", "ABSENT");
        String gone = student(school, c6, "Gone", "ARCHIVED");
        write("update lms_students set updated_at = timestamptz '2026-11-01 08:00+07' where id = ?", gone);
        String longGone = student(school, c6, "Long gone", "ARCHIVED");
        write("update lms_students set updated_at = timestamptz '2026-03-01 08:00+07' where id = ?", longGone);
        student(school, c6, "Paused", "INACTIVE");

        TrainingMonitor all = monitor.monitor(tenant, null, 4, null);

        assertThat(all.studentTotal()).isEqualTo(1);
        assertThat(all.students()).singleElement().satisfies(s -> {
            assertThat(s.name()).isEqualTo("Binh");
            assertThat(s.idleWeeks()).isEqualTo(2);
            assertThat(s.absentOften()).isTrue();
            assertThat(s.lowScore()).isFalse();
        });
        MonitorUnit a = unit(all, school);
        assertThat(a.studentCount()).isEqualTo(3);
        assertThat(a.now().left()).isEqualTo(1);
        assertThat(a.now().watch()).isEqualTo(1);
        assertThat(a.weeks().getLast().watch()).isEqualTo(1);
    }

    @Test
    void theCallersSchoolsAndTenantAreTheLimit() {
        attempt(assignment(c6, quiz("Mạng"), "training", "2026-11-06"), an, 80, "2026-11-04");
        assertThat(otherStudent).isNotNull();

        assertThat(monitor.monitor(tenant, null, 4, List.of(other)).units()).extracting(MonitorUnit::id).containsExactly(other);
        assertThat(monitor.monitor(tenant, null, 4, List.of()).units()).isEmpty();
        assertThat(monitor.monitor(id(), null, 4, null).units()).isEmpty();
        assertThatThrownBy(() -> monitor.monitor(id(), school, 4, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    private static MonitorUnit unit(TrainingMonitor monitor, String id) {
        return monitor.units().stream().filter(u -> u.id().equals(id)).findFirst().orElseThrow();
    }

    private String operational(String name) {
        String id = school(tenant, name);
        write("insert into school_operational_profiles (school_id, tenant_id, school_type, onboarding_status, created_at, updated_at)"
                + " values (?, ?, 'SECONDARY', 'ACTIVE', now(), now())", id, tenant);
        return id;
    }

    private String student(String schoolId, String classId, String name, String status) {
        String id = id();
        write("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, student_code, full_name, status)"
                + " values (?, timestamptz '2026-08-01 08:00+07', timestamptz '2026-08-01 08:00+07', ?, ?, ?, ?, ?, ?)",
                id, tenant, schoolId, classId, id, name, status);
        return id;
    }

    private String quiz(String topicName) {
        String subject = subject(tenant, "Tin " + topicName);
        String level = id();
        write("insert into curriculum_levels (id, tenant_id, subject_id, code, name, status, sort_order, created_at, updated_at)"
                + " values (?, ?, ?, 'L1', 'L1', 'active', 1, now(), now())", level, tenant, subject);
        String topic = id();
        write("insert into curriculum_topics (id, tenant_id, level_id, code, name, status, sort_order, created_at, updated_at)"
                + " values (?, ?, ?, 'T1', ?, 'active', 1, now(), now())", topic, tenant, level, topicName);
        String quiz = id();
        write("insert into lms_quizzes (id, created_at, updated_at, tenant_id, title, category_id) values (?, now(), now(), ?, 'Q', ?)",
                quiz, tenant, topic);
        return quiz;
    }

    /** Due at the end of {@code due}, handed out long before so that no class got work in the last week. */
    private String assignment(String classId, String quiz, String kind, String due) {
        String id = id();
        write("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, quiz_id, kind, status, recipient_mode, due_at)"
                + " values (?, timestamptz '2026-10-01 08:00+07', now(), ?, ?, ?, ?, 'published', 'class', ?)",
                id, tenant, classId, quiz, kind, at(due, "23:59"));
        return id;
    }

    private void attempt(String assignment, String student, double percent, String day) {
        write("insert into lms_attempts (id, updated_at, tenant_id, assignment_id, student_id, status, percent, started_at, submitted_at)"
                + " values (?, now(), ?, ?, ?, 'graded', ?, ?, ?)", id(), tenant, assignment, student, percent, at(day, "19:00"), at(day, "19:30"));
    }

    private void mark(String classId, String subject, String student, String day, String status) {
        write("insert into lms_attendance_records (id, tenant_id, class_id, student_id, subject_id, attendance_date, lesson_index, status,"
                + " updated_by, created_at, updated_at) values (?, ?, ?, ?, ?, cast(? as date), 1, ?, 't', now(), now())",
                id(), tenant, classId, student, subject, day, status);
    }
}
