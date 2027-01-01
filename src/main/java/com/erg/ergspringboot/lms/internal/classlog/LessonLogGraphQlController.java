package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.lms.internal.classlog.LessonLogCommandUseCase.AttendanceMark;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.CurriculumLessonRow;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogChange;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogClassYear;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogPeriod;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogReopenRequest;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogReview;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogStats;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeek;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeekApproval;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonReportMatrix;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/**
 * Class-log (so dau bai) GraphQL entry points. Reads and writes of the log and the per-period attendance are live
 * (CBG B3-B5); the report matrix and the reminder are CBG B7.
 */
@Controller
public class LessonLogGraphQlController {

    private static final String[] READ = {"lms.class_log.read", "lms.manage", "*"};
    private static final String[] WRITE = {"lms.class_log.write", "lms.manage", "*"};
    private static final String[] APPROVE = {"lms.class_log.approve", "*"};
    /** The day's periods are the attendance screen as well as the log. */
    private static final String[] DAY_READ = {"lms.attendance.read", "lms.class_log.read", "lms.manage", "*"};
    private static final String[] REPORT_READ = {"lms.class_log.report.read", "timekeeping.approve", "lms.manage", "*"};
    private static final String[] REMIND = {"timekeeping.approve", "lms.manage", "*"};

    private final LessonLogQueryUseCase queries;
    private final LessonLogCommandUseCase commands;
    private final LessonReportService reports;
    private final LessonLogReviewUseCase reviews;
    private final GraphQlAccessSupport access;

    public LessonLogGraphQlController(LessonLogQueryUseCase queries, LessonLogCommandUseCase commands, LessonReportService reports,
                                     LessonLogReviewUseCase reviews,
                                     GraphQlAccessSupport access) {
        this.queries = queries;
        this.commands = commands;
        this.reports = reports;
        this.reviews = reviews;
        this.access = access;
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogTeacherWeek")
    public LessonLogWeek lessonLogTeacherWeek(@Argument String weekStart, @Argument String session, @Argument String status) {
        ErgPrincipal principal = principal(READ);
        return queries.teacherWeek(tenant(principal), principal.userId(), weekStart, session, status);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogClassWeek")
    public LessonLogWeek lessonLogClassWeek(@Argument String classId, @Argument String weekStart) {
        ErgPrincipal principal = principal(READ);
        String tenantId = tenant(principal);
        access.assertClassScope(principal, classId, queries.schoolOf(tenantId, classId));
        return queries.classWeek(tenantId, classId, weekStart);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogClassYear")
    public LessonLogClassYear lessonLogClassYear(@Argument String classId, @Argument String date, @Argument String subjectId) {
        ErgPrincipal principal = principal(READ);
        String tenantId = tenant(principal);
        access.assertClassScope(principal, classId, queries.schoolOf(tenantId, classId));
        return queries.classYear(tenantId, classId, date, subjectId);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogChanges")
    public List<LessonLogChange> lessonLogChanges(@Argument String weekStart, @Argument String classId) {
        ErgPrincipal principal = principal(READ);
        String tenantId = tenant(principal);
        if (classId != null) access.assertClassScope(principal, classId, queries.schoolOf(tenantId, classId));
        return queries.changes(tenantId, principal.userId(), weekStart, classId);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogCurriculum")
    public List<CurriculumLessonRow> lessonLogCurriculum(@Argument String classId, @Argument String subjectId) {
        ErgPrincipal principal = principal(READ);
        String tenantId = tenant(principal);
        access.assertClassScope(principal, classId, queries.schoolOf(tenantId, classId));
        return queries.curriculum(tenantId, classId, subjectId);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "teacherDayPeriods")
    public List<LessonLogPeriod> teacherDayPeriods(@Argument String date) {
        ErgPrincipal principal = principal(DAY_READ);
        return queries.teacherDayPeriods(tenant(principal), principal.userId(), date);
    }

    /** The school week shared by the timetable and the class log; any signed-in user of the tenant may ask. */
    @SchemaMapping(typeName = "LmsQuery", field = "schoolWeekNo")
    public int schoolWeekNo(@Argument String weekStart, @Argument String schoolId) {
        return queries.weekNo(tenant(access.currentPrincipal()), schoolId, weekStart);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonReportMatrix")
    public LessonReportMatrix lessonReportMatrix(@Argument String weekStart, @Argument String schoolId, @Argument String subjectId) {
        ErgPrincipal principal = principal(REPORT_READ);
        if (schoolId != null) access.assertEducationUnitScope(principal, schoolId);
        return reports.matrix(tenant(principal), weekStart, schoolId, subjectId, access.restrictedEducationUnitIds(principal));
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogReview")
    public List<LessonLogReview> lessonLogReview(@Argument String weekStart, @Argument String schoolId, @Argument String teacherId) {
        ErgPrincipal principal = principal(REPORT_READ);
        if (schoolId != null) access.assertEducationUnitScope(principal, schoolId);
        return reviews.review(tenant(principal), weekStart, schoolId, teacherId, access.restrictedEducationUnitIds(principal));
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogReviewChanges")
    public List<LessonLogChange> lessonLogReviewChanges(@Argument String weekStart, @Argument String schoolId, @Argument String teacherId) {
        ErgPrincipal principal = principal(REPORT_READ);
        access.assertEducationUnitScope(principal, schoolId);
        return queries.reviewChanges(tenant(principal), teacherId, schoolId, weekStart);
    }

    @SchemaMapping(typeName = "LmsQuery", field = "lessonLogReopenRequests")
    public List<LessonLogReopenRequest> lessonLogReopenRequests() {
        ErgPrincipal principal = principal(REPORT_READ);
        return reviews.openRequests(tenant(principal), access.restrictedEducationUnitIds(principal));
    }

    @MutationMapping
    public LessonLogWeekApproval approveLessonLogWeek(@Argument LessonLogWeekInput input) {
        ErgPrincipal principal = approver(input);
        return reviews.approve(tenant(principal), principal.userId(), input.teacherId(), input.schoolId(), input.weekStart());
    }

    @MutationMapping
    public LessonLogWeekApproval reopenLessonLogWeek(@Argument LessonLogWeekInput input, @Argument String note) {
        ErgPrincipal principal = approver(input);
        return reviews.reopen(tenant(principal), principal.userId(), input.teacherId(), input.schoolId(), input.weekStart(), note);
    }

    @MutationMapping
    public LessonLogWeekApproval declineLessonLogReopen(@Argument LessonLogWeekInput input, @Argument String note) {
        ErgPrincipal principal = approver(input);
        return reviews.declineReopen(tenant(principal), principal.userId(), input.teacherId(), input.schoolId(), input.weekStart(), note);
    }

    /** The teacher's own locked week: the caller is always the teacher, so no school scope is needed. */
    @MutationMapping
    public LessonLogWeekApproval requestLessonLogReopen(@Argument String weekStart, @Argument String schoolId, @Argument String reason) {
        ErgPrincipal principal = principal(WRITE);
        return reviews.requestReopen(tenant(principal), principal.userId(), schoolId, weekStart, reason);
    }

    private ErgPrincipal approver(LessonLogWeekInput input) {
        ErgPrincipal principal = principal(APPROVE);
        access.assertEducationUnitScope(principal, input.schoolId());
        return principal;
    }

    @MutationMapping
    public LessonLogPeriod updateLessonLogEntry(@Argument UpdateLessonLogEntryInput input) {
        ErgPrincipal principal = principal(WRITE);
        return commands.update(tenant(principal), principal.userId(), input.eventId(), input.date(), input.periodNo(),
                input.actualPeriod(), input.extraPeriods(), input.comment(), input.expectedVersion());
    }

    @MutationMapping
    public LessonLogStats confirmLessonLogWeek(@Argument String weekStart) {
        ErgPrincipal principal = principal(WRITE);
        return commands.confirmWeek(tenant(principal), principal.userId(), weekStart);
    }

    @MutationMapping
    public LessonLogPeriod saveAttendanceAndLog(@Argument SaveAttendanceAndLogInput input) {
        ErgPrincipal principal = principal(WRITE);
        access.assertPermission(principal, "lms.attendance.write", "lms.manage", "*");
        List<AttendanceMark> marks = input.records().stream().map(r -> new AttendanceMark(r.studentId(), r.status(), r.seenStatus())).toList();
        return commands.saveAttendanceAndLog(tenant(principal), principal.userId(), input.eventId(), input.date(),
                input.periodNo(), marks, input.actualPeriod(), input.extraPeriods(), input.comment(), input.expectedVersion());
    }

    @MutationMapping
    public int remindLessonReport(@Argument List<String> teacherIds) {
        ErgPrincipal principal = principal(REMIND);
        return reports.remind(tenant(principal), principal.userId(), teacherIds, access.restrictedEducationUnitIds(principal));
    }

    private ErgPrincipal principal(String... permissions) {
        ErgPrincipal principal = access.currentPrincipal();
        access.assertPermission(principal, permissions);
        return principal;
    }

    private String tenant(ErgPrincipal principal) {
        return access.verifiedTenantId(principal, null);
    }

    public record UpdateLessonLogEntryInput(String eventId, String date, int periodNo, int actualPeriod, List<Integer> extraPeriods,
                                            String comment, Integer expectedVersion) {}

    public record LessonLogWeekInput(String teacherId, String schoolId, String weekStart) {}

    public record LessonLogAttendanceInput(String studentId, String status, String seenStatus) {}

    public record SaveAttendanceAndLogInput(String eventId, String date, int periodNo, List<LessonLogAttendanceInput> records,
                                            int actualPeriod, List<Integer> extraPeriods, String comment, Integer expectedVersion) {}
}
