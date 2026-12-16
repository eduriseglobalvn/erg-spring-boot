package com.erg.ergspringboot.lms.internal.classlog;

import java.time.LocalDate;
import java.util.List;

/** GraphQL shapes of the class log (schema 55-class-log.graphqls); dates travel as ISO strings via the Date scalar. */
public final class LessonLogDtos {

    private LessonLogDtos() {}

    public record LessonLogWeek(LocalDate weekStart, LocalDate weekEnd, int weekNo, List<LessonLogDay> days,
                                LessonLogStats stats, LessonLogLag lagChip) {}

    /** Every period of one class in one school year, for the attendance totals of a term or the year. */
    public record LessonLogClassYear(LocalDate from, LocalDate to, List<LessonLogPeriod> periods) {}

    /** {@code holiday} is the day off set by the admin (null on a school day); {@code holidayAction} is KEEP or CANCEL. */
    public record LessonLogDay(LocalDate date, String session, List<LessonLogPeriod> periods, String holiday, String holidayAction) {}

    record DayOff(String name, String teachingAction) {}

    /** {@code started}: the lesson (the first period of its block) has begun, so the log can be written. */
    public record LessonLogPeriod(String eventId, LocalDate date, int periodNo, String classId, String className,
                                  String subjectId, String subjectName, String teacherName, int ppctPeriod, int actualPeriod, String lessonTitle,
                                  List<LessonLogAbsentee> absentees, String comment, String status, boolean late,
                                  boolean happened, int version, Integer curriculumPeriodCount,
                                  List<Integer> extraPeriods, boolean backfilled, boolean started) {

        /** Before a period could cover several lessons: one lesson, entered on time. */
        public LessonLogPeriod(String eventId, LocalDate date, int periodNo, String classId, String className,
                               String subjectId, String subjectName, String teacherName, int ppctPeriod, int actualPeriod, String lessonTitle,
                               List<LessonLogAbsentee> absentees, String comment, String status, boolean late,
                               boolean happened, int version, Integer curriculumPeriodCount) {
            this(eventId, date, periodNo, classId, className, subjectId, subjectName, teacherName, ppctPeriod, actualPeriod, lessonTitle,
                    absentees, comment, status, late, happened, version, curriculumPeriodCount, List.of(), false, happened);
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

    public record LessonLogStats(int taught, int confirmed, int pending) {}

    public record LessonLogLag(String classId, String className, int lag) {}

    public record LessonLogChange(String id, String at, String actorId, String actorName, String classId, String className,
                                  LocalDate date, int periodNo, String field, String oldValue, String newValue) {}

    public record CurriculumLessonRow(String topic, int period, String title) {}

    public record LessonReportMatrix(LocalDate weekStart, List<LocalDate> days, LessonReportStats stats, List<LessonReportRow> rows) {}

    /** Period counts: all taught periods of the week and how many of them are on time, late or missing. */
    public record LessonReportStats(int periods, int teachers, int schools, int onTime, int late, int missing) {}

    public record LessonReportRow(String teacherId, String teacherName, String schoolName, List<LessonReportCell> cells) {}

    public record LessonReportCell(LocalDate date, String state, int periods) {}
}
