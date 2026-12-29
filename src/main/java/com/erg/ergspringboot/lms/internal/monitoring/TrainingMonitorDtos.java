package com.erg.ergspringboot.lms.internal.monitoring;

import java.time.LocalDate;
import java.util.List;

/** What "Giám sát đào tạo" reads: plain counts per week, so the screen can add units up and compute any rate from them. */
public final class TrainingMonitorDtos {

    private TrainingMonitorDtos() {
    }

    /**
     * One Monday-Sunday week of a unit. {@code assigned}/{@code done}/{@code good}/{@code weak} count students who had work due that
     * week; {@code tasks}/{@code onTime}/{@code late} count (student, assignment) pairs. Score sums are percents (0-100).
     */
    public record MonitorWeek(int assigned, int done, int good, int weak, double scoreSum, int scored,
                       int tasks, int onTime, int late,
                       double practiceSum, int practiceCount, double testSum, int testCount,
                       int turns, int excused, int absent, int lessons, int lessonsOnTime, int watch) {}

    /** Students of a unit on one topic over the whole window. */
    public record MonitorTopicCount(int assigned, int done, int good, int weak) {}

    public record MonitorTier(String key, int students) {}

    /** Situation of a unit at the end of the window. */
    public record MonitorNow(int left, int joined, int absentOften, int idle, int lowScore, int watch,
                      int assignments, int classesWithoutWork, int unmarkedLessons, int openQuestions,
                      int classesOnPace, int classesSlightlyBehind, int classesFarBehind, Integer periodsBehind) {}

    /** A school, or a class when one school is asked for. */
    public record MonitorUnit(String id, String name, String schoolId, String district, String schoolType, int classCount, int studentCount,
                       int classesWithTeacher, List<MonitorWeek> weeks, List<MonitorTopicCount> topics, List<MonitorTier> tiers,
                       MonitorNow now) {}

    public record MonitorClass(String id, String name, String schoolId, String schoolName, MonitorWeek week) {}

    /** A student with at least two of the three warning signs. */
    public record MonitorStudent(String id, String name, String classId, String className, String schoolId, String schoolName,
                          Double absencePercent, int idleWeeks, Double averagePercent,
                          boolean absentOften, boolean idle, boolean lowScore) {}

    public record MonitorTeacher(String id, String name, int missingReports, int classCount, int studentCount, int assigned, int done,
                                 double scoreSum, int scored) {}

    public record MonitorHour(int hour, int students) {}

    /** {@code at}: when the figures were read, as an ISO time with offset. */
    public record MonitorLive(int now, String at, List<MonitorHour> hours) {}

    public record MonitorPeriod(LocalDate start, LocalDate end) {}

    /** The rules behind the figures, so the screen never states another number than the one used. */
    public record MonitorRules(int goodPercent, int weakPercent, int absencePercent, int absenceMinimum, int idleWeeks, int signs, int signWeeks) {}

    public record TrainingMonitor(List<MonitorPeriod> weeks, List<String> topics, List<MonitorUnit> units, List<MonitorClass> lowestClasses,
                           List<MonitorStudent> students, int studentTotal, List<MonitorTeacher> teachers, MonitorLive live,
                           MonitorRules rules) {}
}
