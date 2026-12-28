package com.erg.ergspringboot.lms.internal.classlog;

import java.time.LocalDate;
import java.util.List;

/** GraphQL shapes of the class log (schema 55-class-log.graphqls); dates travel as ISO strings via the Date scalar. */
public final class LessonLogDtos {

    private LessonLogDtos() {}

    public record LessonLogWeek(LocalDate weekStart, LocalDate weekEnd, int weekNo, List<LessonLogDay> days,
                                LessonLogStats stats, LessonLogLag lagChip, List<LessonLogWeekApproval> approvals) {}

    /** Confirmation of Phòng đào tạo for one school of one teacher's week; {@code events} is its whole history, oldest first. */
    public record LessonLogWeekApproval(String schoolId, String schoolName, boolean locked, boolean reopenRequested,
                                        List<LessonLogWeekEvent> events) {}

    public record LessonLogWeekEvent(String id, String action, String actorName, String note, String at) {}

    /** {@code upcoming}: periods not taught yet; the week can be confirmed when it and {@code stats.pending} are 0. */
    public record LessonLogReview(String teacherId, String teacherName, List<LessonLogPeriod> periods, LessonLogStats stats,
                                  int upcoming, LessonLogWeekApproval approval) {}

    public record LessonLogReopenRequest(String teacherId, String teacherName, String schoolId, String schoolName,
                                         LocalDate weekStart, String reason, String at) {}

    /** Every period of one class in one school year, for the attendance totals of a term or the year. */
    public record LessonLogClassYear(LocalDate from, LocalDate to, List<LessonLogPeriod> periods) {}

    /** {@code holiday} is the day off set by the admin (null on a school day); {@code holidayAction} is KEEP or CANCEL. */
    public record LessonLogDay(LocalDate date, String session, List<LessonLogPeriod> periods, String holiday, String holidayAction) {}

    record DayOff(String name, String teachingAction) {}

    /**
     * {@code started}: the lesson (the first period of its block) has begun, so the log can be written;
     * {@code locked}: Phòng đào tạo confirmed the week; {@code attendancePeriods}: the periods whose attendance the save
     * that returned this period wrote (this one and the ones it was copied to), empty on a read.
     */
    public record LessonLogPeriod(String eventId, LocalDate date, int periodNo, String classId, String className,
                                  String subjectId, String subjectName, String teacherName, int ppctPeriod, int actualPeriod, String lessonTitle,
                                  List<LessonLogAbsentee> absentees, List<LessonLogStudent> lateStudents, String comment, String status, boolean late,
                                  boolean happened, int version, Integer curriculumPeriodCount,
                                  List<Integer> extraPeriods, boolean backfilled, boolean started, boolean locked,
                                  List<Integer> attendancePeriods) {

        /** Before a period could cover several lessons: one lesson, entered on time. */
        public LessonLogPeriod(String eventId, LocalDate date, int periodNo, String classId, String className,
                               String subjectId, String subjectName, String teacherName, int ppctPeriod, int actualPeriod, String lessonTitle,
                               List<LessonLogAbsentee> absentees, String comment, String status, boolean late,
                               boolean happened, int version, Integer curriculumPeriodCount) {
            this(eventId, date, periodNo, classId, className, subjectId, subjectName, teacherName, ppctPeriod, actualPeriod, lessonTitle,
                    absentees, List.of(), comment, status, late, happened, version, curriculumPeriodCount, List.of(), false, happened, false,
                    List.of());
        }

        /** The furthest KCT period this period reached (several lessons may be taught in one period). */
        public int reachedPeriod() {
            return Math.max(actualPeriod, extraPeriods.stream().mapToInt(Integer::intValue).max().orElse(actualPeriod));
        }

        /** Owed by the teacher: taught, not confirmed, and not a period the timetable only received after its day. */
        public boolean owed() {
            return happened && !backfilled && !"CONFIRMED".equals(status);
        }
    }

    public record LessonLogAbsentee(String studentId, String shortName, boolean excused) {}

    /** A student who came late to the period: present, so never among the absentees. */
    public record LessonLogStudent(String studentId, String shortName) {}

    /** {@code skippedClosed}: periods a confirmation left out because their month is closed; 0 on a read. */
    public record LessonLogStats(int taught, int confirmed, int pending, int skippedClosed) {}

    public record LessonLogLag(String classId, String className, int lag) {}

    public record LessonLogChange(String id, String at, String actorId, String actorName, String classId, String className,
                                  LocalDate date, int periodNo, String field, String oldValue, String newValue) {}

    public record CurriculumLessonRow(String topic, int period, String title) {}

    public record LessonReportMatrix(LocalDate weekStart, List<LocalDate> days, LessonReportStats stats, List<LessonReportRow> rows,
                                     List<LessonReportTeacher> teachers) {}

    public record LessonReportTeacher(String teacherId, String teacherName) {}

    /** Period counts: all taught periods of the week and how many of them are on time, late or missing. */
    public record LessonReportStats(int periods, int teachers, int schools, int onTime, int late, int missing) {}

    /** One teacher at one school; {@code approved}: Phòng đào tạo confirmed that week and it is still locked. */
    public record LessonReportRow(String teacherId, String teacherName, String schoolId, String schoolName, boolean approved,
                                  List<LessonReportCell> cells) {}

    public record LessonReportCell(LocalDate date, String state, int periods) {}
}
