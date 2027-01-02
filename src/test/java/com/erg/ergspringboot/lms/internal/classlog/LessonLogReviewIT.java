package com.erg.ergspringboot.lms.internal.classlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

import com.erg.ergspringboot.calendar.TeachingScheduleITBase;
import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.lms.LmsAcademicRecordOperations;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogCommandUseCase.AttendanceMark;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogReview;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeekApproval;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Phòng đào tạo confirms a teacher's week (V258) on a real database. Clock: Thu 12/11/2026 08:00 Vietnam. */
class LessonLogReviewIT extends TeachingScheduleITBase {

    private static final String MONDAY = "2026-11-09";
    private static final String LAST_MONDAY = "2026-11-02";

    @Autowired LessonLogReviewUseCase reviews;
    @Autowired LessonLogCommandUseCase commands;
    @Autowired LessonLogQueryUseCase queries;
    @Autowired LmsAcademicRecordOperations attendance;

    private String codeOf(Runnable action) {
        return ((ApiException) org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, action::run)).getCode();
    }

    @Test
    void aConfirmedWeekIsLockedUntilAnAdminReopensItAndNothingEarlierIsLost() {
        String tenant = id();
        String school = school(tenant, "THCS Nguyen Du");
        String elsewhere = school(tenant, "THCS Tran Phu");
        // the school year begins with the timetable, so the first lesson is period 1 of the plan
        write("insert into school_academic_years (id, tenant_id, school_id, start_year, end_year, status, starts_on)"
                + " values (?, ?, ?, 2026, 2027, 'CURRENT', cast(? as date))", id(), tenant, school, LAST_MONDAY);
        String classId = classroom(tenant, school, "6A6");
        String otherClass = classroom(tenant, elsewhere, "7B");
        String subject = subject(tenant, "Tin hoc");
        String binh = user(tenant, "Binh Tran");
        String head = user(tenant, "Truong phong A");
        String batch = batch(tenant, school, "PUBLISHED", "HK1");
        String lesson = event(tenant, batch, school, classId, subject, "PUBLISHED", at(LAST_MONDAY, "08:00"), 1, binh, null, null);
        String away = event(tenant, batch(tenant, elsewhere, "PUBLISHED", "HK1"), elsewhere, otherClass, subject, "PUBLISHED",
                at("2026-11-03", "08:00"), 1, binh, null, null);
        event(tenant, batch, school, classId, subject, "PUBLISHED", at("2026-11-13", "08:00"), 1, binh, null, null);
        String minh = id().substring(0, 24);
        write("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, full_name)"
                + " values (?, now(), now(), ?, ?, ?, 'Nguyen Van Minh')", minh, tenant, school, classId);

        // a period not logged yet, or not taught yet, blocks the confirmation
        assertThat(codeOf(() -> reviews.approve(tenant, head, binh, school, LAST_MONDAY))).isEqualTo("WEEK_NOT_COMPLETE");
        assertThat(codeOf(() -> reviews.approve(tenant, head, binh, school, MONDAY))).isEqualTo("WEEK_NOT_COMPLETE");
        commands.saveAttendanceAndLog(tenant, binh, lesson, LAST_MONDAY, 1, List.of(new AttendanceMark(minh, "ABSENT")), 1, null, "Tot", 0);
        commands.confirmWeek(tenant, binh, LAST_MONDAY);

        LessonLogWeekApproval approved = reviews.approve(tenant, head, binh, school, LAST_MONDAY);
        assertThat(approved.locked()).isTrue();
        assertThat(approved.schoolName()).isEqualTo("THCS Nguyen Du");
        assertThat(approved.events()).singleElement().satisfies(e -> {
            assertThat(e.actorName()).isEqualTo("Truong phong A");
            assertThat(e.at()).isEqualTo(NOW.toString());
        });
        assertThat(reviews.approve(tenant, head, binh, school, LAST_MONDAY).events()).as("a second click").hasSize(1);

        // the admin reads every school, one school, or one teacher at every school, always within the scope
        assertThat(reviews.review(tenant, LAST_MONDAY, null, null, null)).extracting(r -> r.approval().schoolName())
                .containsExactly("THCS Nguyen Du", "THCS Tran Phu");
        assertThat(reviews.review(tenant, LAST_MONDAY, null, null, List.of(elsewhere))).extracting(r -> r.approval().schoolId())
                .containsExactly(elsewhere);
        assertThat(reviews.review(tenant, LAST_MONDAY, null, null, List.of())).isEmpty();
        assertThat(reviews.review(tenant, LAST_MONDAY, null, binh, null)).extracting(r -> r.approval().schoolName() + ":" + r.approval().locked())
                .containsExactly("THCS Nguyen Du:true", "THCS Tran Phu:false");
        assertThat(reviews.review(tenant, LAST_MONDAY, null, binh, List.of(elsewhere))).singleElement()
                .satisfies(r -> assertThat(r.approval().schoolId()).isEqualTo(elsewhere));
        assertThat(reviews.review(tenant, LAST_MONDAY, school, null, List.of(elsewhere))).isEmpty();
        assertThat(reviews.review(tenant, LAST_MONDAY, school, null, null)).singleElement().satisfies((LessonLogReview r) -> {
            assertThat(r.teacherName()).isEqualTo("Binh Tran");
            assertThat(r.periods()).singleElement().satisfies(p -> assertThat(p.comment()).isEqualTo("Tot"));
            assertThat(r.approval().locked()).isTrue();
        });

        // locked for the log, the attendance of the log and the attendance screen; the other school stays open
        assertThat(codeOf(() -> commands.update(tenant, binh, lesson, LAST_MONDAY, 1, 2, null, "Sua", null))).isEqualTo("WEEK_LOCKED");
        assertThat(codeOf(() -> commands.saveAttendanceAndLog(tenant, binh, lesson, LAST_MONDAY, 1,
                List.of(new AttendanceMark(minh, "PRESENT")), 1, null, "Tot", null))).isEqualTo("WEEK_LOCKED");
        assertThat(codeOf(() -> attendance.upsertAttendance(new LmsAcademicRecordOperations.AttendanceCommand(
                tenant, binh, classId, minh, subject, LAST_MONDAY, 1, "PRESENT", null)))).isEqualTo("WEEK_LOCKED");
        commands.update(tenant, binh, away, "2026-11-03", 1, 2, null, "Sua", null);

        // the teacher asks, the one who confirmed is told, an admin declines and then reopens
        assertThat(codeOf(() -> reviews.declineReopen(tenant, head, binh, school, LAST_MONDAY, null))).isEqualTo("NO_REOPEN_REQUEST");
        assertThat(reviews.requestReopen(tenant, binh, school, LAST_MONDAY, "Ghi nham").reopenRequested()).isTrue();
        verify(notifications).enqueue(argThat(c -> c.tenantId().equals(tenant) && c.userIds().equals(List.of(head)) && c.portal().equals("lcms")));
        assertThat(reviews.openRequests(tenant, List.of(elsewhere))).isEmpty();
        assertThat(reviews.openRequests(tenant, List.of(school))).singleElement()
                .satisfies(r -> assertThat(r.reason()).isEqualTo("Ghi nham"));
        assertThat(reviews.declineReopen(tenant, head, binh, school, LAST_MONDAY, null).locked()).isTrue();
        assertThat(reviews.openRequests(tenant, null)).isEmpty();
        assertThat(reviews.reopen(tenant, head, binh, school, LAST_MONDAY, "Sua di").locked()).isFalse();
        assertThat(codeOf(() -> reviews.reopen(tenant, head, binh, school, LAST_MONDAY, null))).isEqualTo("WEEK_NOT_LOCKED");

        // edits after the reopening keep the old values, the absentees included, and the week is confirmed again
        commands.saveAttendanceAndLog(tenant, binh, lesson, LAST_MONDAY, 1, List.of(new AttendanceMark(minh, "LATE")), 2, null, "Tot", null);
        assertThat(queries.reviewChanges(tenant, binh, school, LAST_MONDAY))
                .extracting(c -> c.field() + ":" + c.oldValue() + ">" + c.newValue())
                .containsExactlyInAnyOrder("comment:null>Tot", "actualPeriod:1>2", "absentees:Minh (K)>Minh (trễ)");
        assertThat(reviews.review(tenant, LAST_MONDAY, school, binh, null).getFirst().periods()).singleElement().satisfies(p -> {
            assertThat(p.absentees()).isEmpty();
            assertThat(p.lateStudents()).extracting(s -> s.shortName()).containsExactly("Minh");
        });
        reviews.approve(tenant, head, binh, school, LAST_MONDAY);
        assertThat(queries.teacherWeek(tenant, binh, LAST_MONDAY, null, null).approvals()).singleElement()
                .satisfies(a -> assertThat(a.events()).extracting(e -> e.action())
                        .containsExactly("APPROVED", "REOPEN_REQUESTED", "REOPEN_DECLINED", "REOPENED", "APPROVED"));
    }
}
