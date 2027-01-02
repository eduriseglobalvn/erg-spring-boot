package com.erg.ergspringboot.authorization.catalog;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * One read a screen or chart cannot do without, and the permissions its endpoint takes: any one of {@code anyOf} (empty:
 * every signed-in account) and all of {@code also}; a name that covers another in {@link PermissionUmbrellas} counts.
 * {@code api} is {@code "GET /path"} or a GraphQL field as
 * {@code "lcms.schoolDirectory"}. {@code ScreenAccessIntegrationTest} calls every one of them as every role that opens
 * the screen, so a rule here that is milder than the endpoint's own fails the build.
 */
public record ScreenRead(String api, List<String> anyOf, List<String> also) {

    public boolean allows(Set<String> permissions) {
        return (anyOf.isEmpty() || anyOf.stream().anyMatch(name -> PermissionUmbrellas.holds(permissions, name)))
                && PermissionUmbrellas.holdsAll(permissions, also);
    }

    /** One of each list must be held. */
    List<List<String>> requires() {
        return Stream.concat(Stream.of(anyOf).filter(names -> !names.isEmpty()), also.stream().map(List::of)).toList();
    }

    private static ScreenRead read(String api, String... anyOf) {
        return new ScreenRead(api, List.of(anyOf), List.of());
    }

    private ScreenRead and(String permission) {
        return new ScreenRead(api, anyOf, List.of(permission));
    }

    // Schools and classes
    static final ScreenRead SCHOOL_DIRECTORY = read("lcms.schoolDirectory", "lms.school.read", "lms.school.update");
    static final ScreenRead SCHOOL_OVERVIEWS = read("lcms.schoolOverviews", "lms.school.read", "lms.school.update");
    static final ScreenRead SCHOOL_OPERATIONS = read("lcms.schoolOperations", "lms.school.read", "lms.school.update");
    static final ScreenRead SCHOOL_STUDENTS = read("lcms.schoolStudents", "lms.school.read", "lms.school.update");
    static final ScreenRead SCHOOL_CLASS_TEACHERS = read("lcms.schoolClassTeachers", "lms.class_teacher.read", "lms.class.manage");
    static final ScreenRead TRAINING_MONITOR = read("lms.trainingMonitor", "lms.school.read", "lms.school.update");
    static final ScreenRead CLASS_WORKSPACE = read("lms.classWorkspace", "lms.class.read");
    static final ScreenRead CLASS_ROSTERS = read("lms.classRosters", "lms.class.read");
    static final ScreenRead CLASS_SCORE_BOARD = read("lms.classScoreBoard", "lms.grade.read").and("lms.class.read");
    static final ScreenRead STUDENT_GROUPS = read("lms.studentGroups", "lms.assignment.read");
    static final ScreenRead HOME_ACTIVITY = read("GET /api/v1/lms/home/activity", "lms.assignment.progress.read", "lms.grade.read");

    // Schedule, attendance, class log
    static final ScreenRead CALENDAR = read("lcms.teachingCalendarWorkspace", "lms.schedule.read", "lms.schedule.manage");
    static final ScreenRead SCHEDULE_SCHOOLS = read("lcms.teachingScheduleOverviewSchools", "lms.schedule.read", "lms.schedule.manage");
    static final ScreenRead SCHEDULE_TEACHERS = read("lcms.teachingScheduleOverviewTeachers", "lms.schedule.read", "lms.schedule.manage");
    static final ScreenRead MY_CALENDAR = read("lms.myTeachingCalendar", "lms.schedule.read_self", "lms.schedule.read", "lms.schedule.manage");
    static final ScreenRead DAY_PERIODS = read("lms.teacherDayPeriods", "lms.attendance.read", "lms.class_log.read");
    static final ScreenRead LESSON_LOG_WEEK = read("lms.lessonLogTeacherWeek", "lms.class_log.read");
    static final ScreenRead LESSON_REPORT_MATRIX = read("lms.lessonReportMatrix", "lms.class_log.report.read", "timekeeping.approve");
    static final ScreenRead LESSON_LOG_REVIEW = read("lms.lessonLogReview", "lms.class_log.report.read", "timekeeping.approve");
    static final ScreenRead LESSON_LOG_REOPEN = read("lms.lessonLogReopenRequests", "lms.class_log.report.read", "timekeeping.approve");

    // Homework, question bank, outcomes, student life
    static final ScreenRead HOMEWORK = read("lms.teacherHomeworkWorkspace", "lms.assignment.read");
    static final ScreenRead QUESTION_BANK = read("lcms.questionBankWorkspace", "lms.exercise.read", "lms.quiz.read");
    static final ScreenRead GAME_SOURCES = read("GET /api/v1/lms/games/sources", "lms.games.host");
    static final ScreenRead GAME_ROOMS = read("GET /api/v1/lms/games/rooms", "lms.games.host");
    static final ScreenRead SELF_PRACTICE_TOPICS = read("elearning.selfPracticeTopics", "curriculum.manage");
    static final ScreenRead DISCUSSION_CLASSES = read("elearning.discussionModerationClasses", "elearning.discussion.moderate");
    static final ScreenRead LEADERBOARD_CLASSES = read("elearning.leaderboardClasses", "elearning.leaderboard.manage");
    static final ScreenRead RANK_SETTINGS = read("elearning.rankSettings", "elearning.leaderboard.manage");
    static final ScreenRead COMPETENCIES = read("GET /api/v1/learning-outcomes/competencies", "learning.outcomes.read", "learning.outcomes.manage");
    static final ScreenRead LEARNING_PATHS = read("GET /api/v1/learning-outcomes/paths", "learning.outcomes.read", "learning.outcomes.manage");

    // Timekeeping
    static final ScreenRead TODAY = read("GET /api/v1/timekeeping/admin/today", "timekeeping.read", "timekeeping.manage");
    static final ScreenRead SCHOOL_PUNCHES = read("GET /api/v1/timekeeping/admin/school-punches", "timekeeping.read", "timekeeping.manage");
    static final ScreenRead TIMESHEET = read("GET /api/v1/timekeeping/admin/timesheet", "timekeeping.read", "timekeeping.manage");
    static final ScreenRead APPROVALS = read("GET /api/v1/timekeeping/approvals", "timekeeping.approve", "timekeeping.manage");
    static final ScreenRead TEACHING_PERIODS = read("GET /api/v1/timekeeping/admin/teaching/periods",
            "timekeeping.teaching.read", "timekeeping.approve", "timekeeping.manage");
    static final ScreenRead TEACHING_MONTH = read("GET /api/v1/timekeeping/admin/teaching/months/{month}",
            "timekeeping.teaching.read", "timekeeping.approve", "timekeeping.manage");
    static final ScreenRead SITES = read("GET /api/v1/timekeeping/admin/sites", "timekeeping.read", "timekeeping.manage");
    static final ScreenRead MY_CLOCK = read("GET /api/v1/timekeeping/me/clock", "timekeeping.self");
    static final ScreenRead MY_MONTH = read("GET /api/v1/timekeeping/me/month", "timekeeping.self");

    // Platform
    static final ScreenRead ADMIN_INBOX = read("GET /api/v1/notifications?portal=lcms");
    static final ScreenRead TEACHER_INBOX = read("GET /api/v1/notifications?portal=lms");
    static final ScreenRead USERS = read("GET /api/v1/admin/users", "users.read", "users.manage");
    static final ScreenRead SECURITY_FEED = read("GET /api/v1/admin/users/security-feed", "users.activity.read");
    static final ScreenRead IAM_CATALOG = read("GET /api/v1/iam/catalog", "rbac.role.read");
    static final ScreenRead IAM_OVERVIEW = read("GET /api/v1/iam/overview", "rbac.role.read");
    static final ScreenRead AUDIT_EVENTS = read("GET /api/v1/audit/events", "audit.read", "audit.manage");
    static final ScreenRead CHAT_REPORTS = read("elearning.chatReports", "support.ticket.manage");
    static final ScreenRead SUPPORT_QUEUE = read("elearning.chatSupportQueue", "support.ticket.manage");
    static final ScreenRead CONNECTORS = read("GET /api/v1/enterprise-connectors", "enterprise.connectors.read", "enterprise.connectors.manage");

    // AMS
    static final ScreenRead AMS_DASHBOARD = read("GET /api/v1/ams/dashboard", "ams.chart.status");
    static final ScreenRead AMS_ASSETS = read("GET /api/v1/ams/assets", "ams.asset.read");
    static final ScreenRead AMS_CATEGORIES = read("GET /api/v1/ams/categories", "ams.asset.read", "ams.lot.read");
    static final ScreenRead AMS_SCHOOLS = read("GET /api/v1/ams/schools", "ams.site.read");
    static final ScreenRead AMS_LOTS = read("GET /api/v1/ams/lots", "ams.lot.read");
    static final ScreenRead AMS_PRINT_JOBS = read("GET /api/v1/ams/print-jobs", "ams.asset.read");
    static final ScreenRead AMS_MOVEMENTS = read("GET /api/v1/ams/movements", "ams.movement.read");
    static final ScreenRead AMS_MINUTES = read("GET /api/v1/ams/minutes", "ams.movement.read");
    static final ScreenRead AMS_INCIDENTS = read("GET /api/v1/ams/incidents", "ams.incident.read");
    static final ScreenRead AMS_AUDIT_ROUNDS = read("GET /api/v1/ams/audit-rounds", "ams.inventory.read");
    static final ScreenRead AMS_CONTRACTS = read("GET /api/v1/ams/contracts", "ams.contract.read");
    static final ScreenRead AMS_DEPRECIATION = read("GET /api/v1/ams/depreciation/{month}", "ams.depreciation.read");
    static final ScreenRead AMS_INVESTMENT = read("GET /api/v1/ams/investment", "ams.chart.cost");
    static final ScreenRead AMS_SHEETS = read("GET /api/v1/ams/sheet-links", "ams.depreciation.export");
    static final ScreenRead AMS_ROLE_USERS = read("GET /api/v1/ams/role-users", "ams.settings.manage");
    static final ScreenRead AMS_ACTIVITY = read("GET /api/v1/ams/activity-log", "ams.activity.read");
}
