package com.erg.ergspringboot.authorization.catalog;

import static com.erg.ergspringboot.authorization.catalog.ScreenRead.ADMIN_INBOX;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_ACTIVITY;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_ASSETS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_AUDIT_ROUNDS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_CATEGORIES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_CONTRACTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_DASHBOARD;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_DEPRECIATION;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_INCIDENTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_INVESTMENT;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_LOTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_MINUTES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_MOVEMENTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_PRINT_JOBS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_ROLE_USERS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_SCHOOLS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AMS_SHEETS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.APPROVALS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.AUDIT_EVENTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.CALENDAR;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.CHAT_REPORTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.CLASS_ROSTERS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.CLASS_SCORE_BOARD;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.CLASS_WORKSPACE;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.COMPETENCIES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.CONNECTORS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.DAY_PERIODS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.DISCUSSION_CLASSES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.GAME_ROOMS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.GAME_SOURCES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.HOMEWORK;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.HOME_ACTIVITY;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.IAM_CATALOG;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.IAM_OVERVIEW;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.LEADERBOARD_CLASSES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.LEARNING_PATHS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.LESSON_LOG_REOPEN;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.LESSON_LOG_REVIEW;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.LESSON_LOG_WEEK;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.LESSON_REPORT_MATRIX;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.MY_CALENDAR;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.MY_CLOCK;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.MY_MONTH;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.QUESTION_BANK;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.RANK_SETTINGS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHEDULE_SCHOOLS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHEDULE_TEACHERS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHOOL_CLASS_TEACHERS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHOOL_DIRECTORY;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHOOL_OPERATIONS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHOOL_OVERVIEWS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHOOL_PUNCHES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SCHOOL_STUDENTS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SECURITY_FEED;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SELF_PRACTICE_TOPICS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SITES;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.STUDENT_GROUPS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.SUPPORT_QUEUE;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.TEACHER_INBOX;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.TEACHING_MONTH;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.TEACHING_PERIODS;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.TIMESHEET;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.TODAY;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.TRAINING_MONITOR;
import static com.erg.ergspringboot.authorization.catalog.ScreenRead.USERS;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Every screen of the staff portals with the permission that opens it, its buttons and its charts or KPI cards that
 * need a permission of their own. The console's «Màn hình» tab and {@code /me/access} read it, so adding a screen,
 * a button or a chart is one line here. {@code ScreenCatalogTest} rejects a name that is not in the permission catalog.
 */
public final class ScreenCatalog {

    /** {@code gate}: without it nobody enters the portal, whatever else they hold. */
    public enum Portal {
        ADMIN("Cổng quản trị", "admin.workspace.access"),
        TEACHER("Cổng giáo viên", "teacher.workspace.access"),
        AMS("Cổng tài sản IT", "ams.workspace.access");

        private final String label;
        private final String gate;

        Portal(String label, String gate) {
            this.label = label;
            this.gate = gate;
        }

        public String label() {
            return label;
        }

        public String gate() {
            return gate;
        }
    }

    /** {@code also}: what the same click needs on top of {@code permission}, because one save writes two things. */
    public record Button(String code, String label, String permission, List<String> also) {
        public boolean openTo(Set<String> permissions) {
            return PermissionUmbrellas.holds(permissions, permission) && PermissionUmbrellas.holdsAll(permissions, also);
        }
    }

    /** A chart or KPI card; {@code code} is unique over all screens because the frontend asks for it by itself. */
    public record Widget(String code, String label, String permission, List<ScreenRead> reads) {
        public boolean openTo(Set<String> permissions) {
            return PermissionUmbrellas.holds(permissions, permission) && reads.stream().allMatch(read -> read.allows(permissions));
        }

        public DataClass dataClass() {
            return ResourceCatalog.dataClass(permission);
        }
    }

    /**
     * {@code open}: any one of these names the right to the screen. {@code reads}: the calls it cannot render without.
     * It opens only when the portal's gate, {@code open} and every read are held, so an open screen always loads. A call
     * the page survives without (the figures a role may lack, a list behind a button) is not listed.
     */
    public record Screen(Portal portal, String group, String code, String label, String path, List<String> open,
                         List<ScreenRead> reads, List<Button> buttons, List<Widget> widgets) {

        public boolean openTo(Set<String> permissions) {
            return PermissionUmbrellas.holds(permissions, portal.gate())
                    && open.stream().anyMatch(name -> PermissionUmbrellas.holds(permissions, name))
                    && reads.stream().allMatch(read -> read.allows(permissions));
        }

        /** Everything the caller must hold besides the portal's gate: one of each list. */
        public List<List<String>> requires() {
            return Stream.concat(Stream.of(open), reads.stream().flatMap(read -> read.requires().stream())).distinct().toList();
        }
    }

    private static final List<Screen> ALL = build();

    private ScreenCatalog() {
    }

    public static List<Screen> all() {
        return ALL;
    }

    public static List<Screen> openTo(Set<String> permissions) {
        return ALL.stream().filter(screen -> screen.openTo(permissions)).toList();
    }

    /**
     * Every path this catalog decides about, sorted. A screen that borrows a page of another portal (a teacher looking
     * as a student) does not claim that page: its own users, the students, have no screens here and would be shut out.
     */
    public static List<String> knownPaths() {
        return ALL.stream().filter(ScreenCatalog::inOwnPortal).map(Screen::path).distinct().sorted().toList();
    }

    private static boolean inOwnPortal(Screen screen) {
        String root = "/" + screen.portal().name().toLowerCase(Locale.ROOT);
        return screen.path().equals(root) || screen.path().startsWith(root + "/");
    }

    private static List<Screen> build() {
        List<Screen> list = new ArrayList<>();
        adminTraining(list);
        adminOperations(list);
        teacher(list);
        ams(list);
        return List.copyOf(list);
    }

    private static void adminTraining(List<Screen> list) {
        Portal portal = Portal.ADMIN;
        add(list, portal, "Chung", "admin.home", "Trang chủ", "/admin", open("admin.workspace.access"),
                reads(SCHOOL_DIRECTORY, SCHOOL_OVERVIEWS), List.of(), List.of(
                widget("admin.home.activity", "Hoạt động đào tạo trong tuần", "lms.assignment.progress.read", HOME_ACTIVITY)));
        add(list, portal, "Chung", "admin.schedule", "Lịch giảng dạy", "/admin/calendar", open("lms.schedule.read"),
                reads(CALENDAR, SCHEDULE_SCHOOLS, SCHEDULE_TEACHERS), List.of(
                button("edit", "Xếp lịch, sửa lịch", "lms.schedule.create", "lms.schedule.update"),
                button("delete", "Xoá lịch", "lms.schedule.delete"),
                button("import", "Nhập lịch từ file", "lms.schedule.import"),
                button("publish", "Công bố lịch", "lms.schedule.publish"),
                button("days_off", "Ngày nghỉ và thứ 7", "timekeeping.manage"),
                button("configure", "Cấu hình tiết học, di chuyển", "lms.schedule.manage")), List.of(
                widget("admin.schedule.overview", "Tổng quan giảng dạy", "lms.schedule.read")));
        add(list, portal, "Chung", "admin.inbox", "Hộp thư", "/admin/notifications", open("admin.workspace.access"),
                reads(ADMIN_INBOX), List.of(
                button("compose", "Soạn và gửi thông báo", "notification.campaign.send"),
                button("approve", "Duyệt đơn chờ trong hộp thư", "timekeeping.approve")), List.of());
        add(list, portal, "Trường & lớp", "admin.schools", "Danh sách trường", "/admin/schools/list",
                open("lms.school.read"),
                reads(SCHOOL_DIRECTORY, SCHOOL_OPERATIONS, TRAINING_MONITOR), List.of(
                button("create", "Thêm trường", "lms.school.create"),
                button("update", "Sửa, thiết lập trường", "lms.school.update"),
                button("archive", "Lưu trữ trường", "lms.school.archive"),
                button("classes", "Thêm, sửa, gộp lớp", "lms.class.manage")), List.of());
        add(list, portal, "Trường & lớp", "admin.students", "Người học", "/admin/schools/students",
                open("lms.student.read"),
                reads(SCHOOL_DIRECTORY, SCHOOL_OPERATIONS, SCHOOL_STUDENTS), List.of(
                button("manage", "Thêm, sửa, khoá học sinh", "lms.student.manage"),
                button("transfer", "Chuyển lớp", "lms.enrollment.manage")), List.of());
        add(list, portal, "Trường & lớp", "admin.class_teachers", "Giáo viên phụ trách", "/admin/schools/class-teachers",
                open("lms.class_teacher.read", "lms.class.manage"),
                reads(SCHOOL_DIRECTORY, SCHOOL_OPERATIONS, SCHOOL_CLASS_TEACHERS), List.of(
                button("assign", "Phân công giáo viên", "lms.class.manage")), List.of());
        add(list, portal, "Trường & lớp", "admin.training_monitor", "Giám sát đào tạo", "/admin/schools/reports",
                open("lms.report.read"),
                reads(SCHOOL_DIRECTORY, SCHOOL_OPERATIONS, TRAINING_MONITOR), List.of(
                button("export", "Xuất báo cáo", "lms.report.export")), List.of(
                widget("admin.training_monitor.kpis", "Chỉ số giám sát đào tạo", "lms.report.read"),
                widget("admin.training_monitor.weekly_quality", "Chất lượng theo tuần", "lms.report.read")));
        add(list, portal, "Trường & lớp", "admin.class_scores", "Bảng điểm lớp", "/admin/schools/scores",
                open("lms.grade.read"),
                reads(SCHOOL_DIRECTORY, SCHOOL_OPERATIONS, CLASS_SCORE_BOARD), List.of(
                button("export", "Xuất bảng điểm", "lms.grade.export"),
                button("finalize", "Chốt điểm", "lms.grade.finalize")), List.of(
                widget("admin.class_scores.summary", "Tổng hợp điểm của lớp", "lms.grade.read")));
        add(list, portal, "Học tập", "admin.self_practice", "Chủ đề tự ôn", "/admin/self-practice", open("curriculum.manage"),
                reads(SELF_PRACTICE_TOPICS), List.of(button("manage", "Thêm, sửa, xoá chủ đề", "curriculum.manage")), List.of());
        add(list, portal, "Học tập", "admin.lesson_reports", "Sổ đầu bài", "/admin/training/lesson-reports",
                open("lms.class_log.report.read", "timekeeping.approve"),
                reads(SCHOOL_DIRECTORY, LESSON_REPORT_MATRIX, LESSON_LOG_REVIEW, LESSON_LOG_REOPEN), List.of(
                button("approve", "Duyệt sổ, xác nhận tuần", "lms.class_log.approve")), List.of(
                widget("admin.lesson_reports.kpis", "Chỉ số ghi sổ đầu bài", "lms.class_log.read")));
        add(list, portal, "Học tập", "admin.discussion", "Thảo luận", "/admin/discussion", open("elearning.discussion.moderate"),
                reads(DISCUSSION_CLASSES), List.of(button("moderate", "Ẩn, xoá bài viết", "elearning.discussion.moderate")), List.of());
        add(list, portal, "Học tập", "admin.chat", "Quản lý chat", "/admin/chat", open("support.ticket.manage"),
                reads(CHAT_REPORTS), List.of(
                button("sanction", "Khoá chat học sinh, trường; sửa từ cấm", "elearning.manage")), List.of());
        add(list, portal, "Học tập", "admin.leaderboard", "Thi đua, Sự kiện, PET học sinh", "/admin/leaderboard",
                open("elearning.leaderboard.manage"),
                reads(LEADERBOARD_CLASSES, RANK_SETTINGS), List.of(
                button("manage", "Đổi luật, mở sự kiện, chỉnh XP", "elearning.leaderboard.manage")), List.of());
        add(list, portal, "Học liệu", "admin.resources", "Kho tài liệu", "/admin/content/resources", open("lms.resource.read"),
                reads(), List.of(button("create", "Thêm tài liệu", "lms.resource.create"),
                        button("update", "Sửa", "lms.resource.update"),
                        button("delete", "Xoá", "lms.resource.delete")), List.of());
        add(list, portal, "Học liệu", "admin.quiz_bank", "Ngân hàng đề", "/admin/content/quiz-bank", open("lms.quiz.read"),
                reads(QUESTION_BANK), List.of(button("create", "Soạn đề", "lms.quiz.create"),
                        button("publish", "Công bố đề", "lms.quiz.publish")), List.of());
        add(list, portal, "Học liệu", "admin.outcomes", "Kết quả học tập", "/admin/learning-outcomes",
                open("learning.outcomes.read"),
                reads(COMPETENCIES, LEARNING_PATHS), List.of(
                button("manage", "Sửa khung kết quả", "learning.outcomes.manage"),
                button("issue", "Cấp chứng nhận", "learning.outcomes.issue_certificate")), List.of());
    }

    private static void adminOperations(List<Screen> list) {
        Portal portal = Portal.ADMIN;
        add(list, portal, "Chấm công", "admin.timekeeping", "Chấm công hôm nay", "/admin/employees/timekeeping",
                open("timekeeping.read"),
                reads(SCHOOL_DIRECTORY, TODAY, SCHOOL_PUNCHES), List.of(button("edit", "Sửa công", "timekeeping.manage")), List.of(
                widget("admin.timekeeping.today_kpis", "Chỉ số chấm công hôm nay", "timekeeping.read"),
                widget("admin.timekeeping.punch_histogram", "Giờ vào làm trong ngày", "timekeeping.read")));
        add(list, portal, "Chấm công", "admin.requests", "Duyệt đơn", "/admin/notifications", open("timekeeping.approve"),
                reads(ADMIN_INBOX, APPROVALS), List.of(button("approve", "Duyệt, từ chối đơn", "timekeeping.approve")), List.of());
        add(list, portal, "Chấm công", "admin.timesheet", "Bảng công", "/admin/employees/timesheet", open("timekeeping.read"),
                reads(SCHOOL_DIRECTORY, TIMESHEET), List.of(button("edit", "Sửa công, chốt kỳ", "timekeeping.manage")), List.of());
        add(list, portal, "Chấm công", "admin.teaching_hours", "Công tiết dạy", "/admin/employees/teaching-hours",
                open("timekeeping.teaching.read", "timekeeping.approve"),
                reads(SCHOOL_DIRECTORY, TEACHING_PERIODS, TEACHING_MONTH), List.of(
                button("approve", "Duyệt báo giảng", "timekeeping.approve")), List.of());
        add(list, portal, "Chấm công", "admin.timekeeping_settings", "Cấu hình chấm công",
                "/admin/employees/timekeeping-settings", open("timekeeping.manage"),
                reads(SCHOOL_DIRECTORY, SITES), List.of(
                button("manage", "Địa điểm, ca làm, chính sách", "timekeeping.manage")), List.of());
        add(list, portal, "Hệ thống", "admin.employees", "Tài khoản nhân sự", "/admin/employees", open("users.read"),
                reads(USERS), List.of(
                button("manage", "Tạo, sửa, khoá, đặt lại mật khẩu", "users.manage"),
                button("assign_role", "Cấp, thu hồi vai trò", "rbac.role.assign")), List.of());
        add(list, portal, "Hệ thống", "admin.access", "Quản lý truy cập", "/admin/access", open("rbac.role.read"),
                reads(IAM_CATALOG, IAM_OVERVIEW), List.of(
                button("assign", "Cấp, thu hồi vai trò", "rbac.role.assign"),
                button("manage", "Tạo, sửa vai trò, nhóm", "rbac.role.manage")), List.of(
                widget("admin.access.holders", "Số người giữ mỗi vai trò", "rbac.role.read"),
                widget("admin.access.activity", "Thao tác và lần bị từ chối 14 ngày", "audit.read"),
                widget("admin.access.matrix", "Vai trò theo sản phẩm", "rbac.role.read"),
                widget("admin.access.review", "Việc cần rà soát", "rbac.role.read")));
        add(list, portal, "Hệ thống", "admin.login_log", "Nhật ký đăng nhập", "/admin/employees/access-logs",
                open("users.activity.read"),
                reads(SECURITY_FEED, USERS), List.of(), List.of());
        add(list, portal, "Hệ thống", "admin.audit_log", "Nhật ký hệ thống", "/admin/settings/audit-log", open("audit.read"),
                reads(AUDIT_EVENTS), List.of(button("export", "Xuất nhật ký", "audit.export"),
                        button("hold", "Giữ bản ghi", "audit.manage")), List.of());
        add(list, portal, "Hệ thống", "admin.support", "Hỗ trợ", "/admin/support", open("support.ticket.manage"),
                reads(SUPPORT_QUEUE), List.of(
                button("answer", "Trả lời, đóng câu hỏi", "support.ticket.manage")), List.of());
        add(list, portal, "Hệ thống", "admin.connectors", "Kết nối hệ thống ngoài", "/admin/integrations/enterprise-connectors",
                open("enterprise.connectors.read"),
                reads(CONNECTORS), List.of(
                button("update", "Sửa kết nối", "enterprise.connectors.manage"),
                button("sync", "Chạy đồng bộ", "enterprise.connectors.sync")), List.of());
    }

    private static void teacher(List<Screen> list) {
        Portal portal = Portal.TEACHER;
        add(list, portal, "Hằng ngày", "teacher.today", "Hôm nay", "/teacher/home", open("lms.dashboard.read"),
                reads(MY_CALENDAR, HOME_ACTIVITY, HOMEWORK), List.of(), List.of());
        add(list, portal, "Hằng ngày", "teacher.schedule", "Lịch dạy", "/teacher/calendar", open("lms.schedule.read"),
                reads(MY_CALENDAR), List.of(button("edit", "Thêm, sửa buổi dạy", "lms.schedule.create")), List.of());
        add(list, portal, "Hằng ngày", "teacher.attendance", "Điểm danh", "/teacher/attendance", open("lms.attendance.read"),
                reads(DAY_PERIODS, CLASS_ROSTERS), List.of(
                button("write", "Ghi điểm danh", "lms.attendance.write", "lms.class_log.write", "lms.class_log.read")), List.of());
        add(list, portal, "Hằng ngày", "teacher.class_log", "Sổ đầu bài", "/teacher/class-log", open("lms.class_log.read"),
                reads(LESSON_LOG_WEEK), List.of(button("write", "Ghi sổ", "lms.class_log.write")), List.of());
        add(list, portal, "Hằng ngày", "teacher.inbox", "Hộp thư", "/teacher/notifications", open("lms.notification.read"),
                reads(TEACHER_INBOX), List.of(button("compose", "Gửi thông báo cho lớp", "notification.campaign.send")), List.of());
        add(list, portal, "Hằng ngày", "teacher.student_preview", "Xem như học sinh", "/student",
                open("elearning.student.preview"),
                reads(), List.of(), List.of());
        add(list, portal, "Giảng dạy", "teacher.assign", "Giao bài, Đề thực hành Office", "/teacher/homework/assign",
                open("lms.assignment.create"),
                reads(QUESTION_BANK, CLASS_ROSTERS), List.of(button("assign", "Giao bài", "lms.assignment.assign")), List.of());
        add(list, portal, "Giảng dạy", "teacher.assignments", "Bài đã giao", "/teacher/homework/progress",
                open("lms.assignment.progress.read"),
                reads(HOMEWORK), List.of(
                button("grade", "Chấm bài", "lms.attempt.grade"),
                button("update", "Sửa bài", "lms.assignment.update"),
                button("delete", "Xoá bài", "lms.assignment.delete")), List.of());
        add(list, portal, "Giảng dạy", "teacher.exercise_bank", "Kho luyện tập", "/teacher/homework/exercise-bank",
                open("lms.exercise.read"),
                reads(QUESTION_BANK), List.of(
                button("create", "Tạo bài luyện", "lms.exercise.create"),
                button("update", "Sửa bài luyện", "lms.exercise.update")), List.of());
        add(list, portal, "Giảng dạy", "teacher.games", "Trò chơi", "/teacher/games", open("lms.games.host"),
                reads(GAME_ROOMS, GAME_SOURCES), List.of(), List.of());
        add(list, portal, "Lớp học", "teacher.students", "Học sinh", "/teacher/homework/class", open("lms.class.read"),
                reads(CLASS_WORKSPACE), List.of(), List.of());
        add(list, portal, "Lớp học", "teacher.student_groups", "Nhóm học sinh", "/teacher/homework/student-groups",
                open("lms.student_group.read"),
                reads(STUDENT_GROUPS), List.of(
                button("create", "Tạo nhóm", "lms.student_group.create"),
                button("update", "Sửa nhóm", "lms.student_group.update"),
                button("delete", "Xoá nhóm", "lms.student_group.delete")), List.of());
        add(list, portal, "Lớp học", "teacher.scores", "Bảng điểm", "/teacher/score", open("lms.grade.read"),
                reads(CLASS_WORKSPACE, CLASS_SCORE_BOARD), List.of(button("write", "Nhập điểm", "lms.grade.write")), List.of());
        add(list, portal, "Lớp học", "teacher.reports", "Báo cáo lớp", "/teacher/reports", open("lms.report.read"),
                reads(CLASS_WORKSPACE, HOMEWORK), List.of(), List.of());
        add(list, portal, "Lớp học", "teacher.leaderboard", "Bảng xếp hạng, Chi tiết XP, PET của lớp", "/teacher/leaderboard",
                open("elearning.leaderboard.manage"),
                reads(LEADERBOARD_CLASSES, RANK_SETTINGS), List.of(), List.of());
        add(list, portal, "Lớp học", "teacher.discussion", "Thảo luận", "/teacher/discussion",
                open("elearning.discussion.moderate"),
                reads(DISCUSSION_CLASSES), List.of(), List.of());
        add(list, portal, "Chấm công", "teacher.timekeeping", "Chấm công hôm nay, Công của tôi, Đơn từ", "/teacher/timekeeping",
                open("timekeeping.self"),
                reads(MY_CLOCK, MY_MONTH), List.of(), List.of());
    }

    private static void ams(List<Screen> list) {
        Portal portal = Portal.AMS;
        add(list, portal, "Tài sản", "ams.home", "Trang chủ", "/ams",
                open("ams.chart.status"),
                reads(AMS_DASHBOARD), List.of(),
                List.of(widget("ams.home.status", "Tình trạng tài sản, tiến độ đưa trường vào sổ", "ams.chart.status"),
                widget("ams.home.remaining_value", "Giá trị còn lại", "ams.chart.cost")));
        add(list, portal, "Tài sản", "ams.assets", "Danh sách tài sản", "/ams/assets",
                open("ams.asset.read"),
                reads(AMS_ASSETS, AMS_CATEGORIES, AMS_SCHOOLS), List.of(button("manage", "Thêm, sửa, tải ảnh", "ams.asset.manage"),
                button("delete", "Xoá tài sản", "ams.asset.delete"),
                button("export", "Xuất danh sách", "ams.asset.export"),
                button("cost", "Sửa giá mua", "ams.cost.edit")),
                List.of(widget("ams.assets.cost", "Cột giá mua, giá trị còn lại", "ams.cost.read")));
        add(list, portal, "Tài sản", "ams.lots", "Nhập lô mua", "/ams/lots/new",
                open("ams.lot.manage"),
                reads(AMS_CATEGORIES, AMS_LOTS), List.of(),
                List.of());
        add(list, portal, "Tài sản", "ams.onboard", "Đưa máy của trường vào sổ", "/ams/onboard",
                open("ams.lot.manage"),
                reads(AMS_CATEGORIES, AMS_SCHOOLS), List.of(),
                List.of());
        add(list, portal, "Tài sản", "ams.labels", "Tem QR", "/ams/labels",
                open("ams.asset.read"),
                reads(AMS_ASSETS, AMS_PRINT_JOBS), List.of(button("manage", "In tem, ghép tem", "ams.label.manage")),
                List.of());
        add(list, portal, "Vận hành", "ams.movements", "Bàn giao, luân chuyển, thu hồi", "/ams/movements",
                open("ams.movement.read"),
                reads(AMS_MOVEMENTS), List.of(button("manage", "Lập phiếu, đổi trạng thái, ký", "ams.movement.manage")),
                List.of());
        add(list, portal, "Vận hành", "ams.minutes", "Biên bản", "/ams/minutes",
                open("ams.movement.read"),
                reads(AMS_MINUTES), List.of(),
                List.of());
        add(list, portal, "Vận hành", "ams.maintenance", "Sự cố và sửa chữa", "/ams/maintenance",
                open("ams.incident.read"),
                reads(AMS_INCIDENTS), List.of(button("report", "Báo sự cố", "ams.incident.report"),
                button("resolve", "Ghi kết quả, đóng sự cố", "ams.incident.resolve")),
                List.of());
        add(list, portal, "Vận hành", "ams.audit", "Kiểm kê", "/ams/audit",
                open("ams.inventory.read"),
                reads(AMS_AUDIT_ROUNDS), List.of(button("run", "Mở đợt, quét, kết thúc đợt", "ams.inventory.run")),
                List.of());
        add(list, portal, "Trường học", "ams.schools", "Trường và phòng máy", "/ams/schools",
                open("ams.site.read"),
                reads(AMS_SCHOOLS), List.of(button("manage", "Thêm, sửa phòng", "ams.site.manage"),
                button("delete", "Xoá phòng", "ams.site.delete")),
                List.of(widget("ams.schools.value", "Giá trị còn lại theo trường", "ams.chart.cost")));
        add(list, portal, "Trường học", "ams.contracts", "Hợp đồng", "/ams/contracts",
                open("ams.contract.read"),
                reads(AMS_CONTRACTS), List.of(button("manage", "Thêm, sửa, tải văn bản", "ams.contract.manage"),
                button("delete", "Xoá hợp đồng", "ams.contract.delete")),
                List.of(widget("ams.contracts.fee", "Phí hằng tháng", "ams.cost.read")));
        add(list, portal, "Tài chính", "ams.depreciation", "Khấu hao", "/ams/depreciation",
                open("ams.depreciation.read"),
                reads(AMS_DEPRECIATION), List.of(button("close", "Chốt kỳ khấu hao", "ams.depreciation.close"),
                button("export", "Xuất file", "ams.depreciation.export")),
                List.of(widget("ams.depreciation.by_period", "Khấu hao theo kỳ", "ams.depreciation.read")));
        add(list, portal, "Tài chính", "ams.investment", "Đầu tư theo trường", "/ams/investment",
                open("ams.chart.cost"),
                reads(AMS_INVESTMENT), List.of(),
                List.of(widget("ams.investment.by_school", "Tiền đầu tư, khấu hao, chi phí sửa theo trường", "ams.chart.cost")));
        add(list, portal, "Tài chính", "ams.sheets", "Liên kết Google Sheets", "/ams/sheets",
                open("ams.depreciation.export"),
                reads(AMS_SHEETS), List.of(button("manage", "Thêm, xoá liên kết", "ams.depreciation.close")),
                List.of());
        add(list, portal, "Hệ thống", "ams.settings", "Danh mục", "/ams/catalog",
                open("ams.settings.manage"),
                reads(AMS_CATEGORIES), List.of(button("manage", "Thêm, sửa loại thiết bị", "ams.settings.manage")),
                List.of());
        add(list, portal, "Hệ thống", "ams.roles", "Người dùng AMS", "/ams/roles",
                open("ams.settings.manage"),
                reads(AMS_ROLE_USERS), List.of(),
                List.of());
        add(list, portal, "Hệ thống", "ams.activity", "Nhật ký hoạt động", "/ams/activity-log",
                open("ams.activity.read"),
                reads(AMS_ACTIVITY), List.of(),
                List.of());
        add(list, portal, "Nhân sự", "ams.timekeeping", "Chấm công của tôi", "/ams/timekeeping", open("timekeeping.self"),
                reads(MY_CLOCK, MY_MONTH), List.of(), List.of());
    }

    private static List<String> open(String... permissions) {
        return List.of(permissions);
    }

    private static List<ScreenRead> reads(ScreenRead... reads) {
        return List.of(reads);
    }

    private static Button button(String code, String label, String permission, String... also) {
        return new Button(code, label, permission, List.of(also));
    }

    private static Widget widget(String code, String label, String permission, ScreenRead... reads) {
        return new Widget(code, label, permission, List.of(reads));
    }

    private static void add(List<Screen> list, Portal portal, String group, String code, String label, String path,
            List<String> open, List<ScreenRead> reads, List<Button> buttons, List<Widget> widgets) {
        list.add(new Screen(portal, group, code, label, path, open, reads, List.copyOf(buttons), List.copyOf(widgets)));
    }
}
