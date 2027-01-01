package com.erg.ergspringboot.authorization.catalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The business view of {@link PermissionCatalog}: product, then the thing people work on, then what can be done
 * to it. One action is one switch in the access console and maps to the permission names the backend checks.
 * Every permission of the catalog is either behind exactly one switch here or named in {@link #hidden()}
 * ({@code ResourceCatalogTest}), so a new permission cannot ship without a place on the screen.
 */
public final class ResourceCatalog {

    /** One switch: {@code code} is unique within its resource, {@code permissions} are granted together. */
    public record ActionDef(String code, String label, List<String> permissions) {
    }

    public record ResourceDef(Product product, String code, String label, List<ActionDef> actions) {
    }

    /** Umbrella names, aliases and permissions no feature uses yet: granted by code paths, never offered as a switch. */
    private static final Set<String> HIDDEN = Set.of(
            "*", "lms.admin", "lms.manage", "lms.read",
            "lms.portal.access", "content.manage", "content.resource.read", "documents.read", "documents.manage",
            "courses.create", "courses.update", "courses.delete", "elearning.read", "elearning.manage",
            "ams.read", "ams.manage", "ams.delete", "ams.finance", "ams.admin");

    /** Prices, monthly fees, depreciation. */
    private static final Set<String> MONEY = Set.of("ams.cost.read", "ams.cost.edit",
            "ams.depreciation.read", "ams.depreciation.close", "ams.depreciation.export", "ams.chart.cost");

    /** Personal data of students, parents, staff and customers, and who did what. */
    private static final Set<String> PERSONAL = Set.of(
            "lms.student.read", "lms.student.manage", "lms.progress.read", "lms.attendance.read", "lms.attendance.export",
            "lms.class_log.read", "lms.class_log.report.read", "lms.grade.read", "lms.grade.export", "lms.assignment.progress.read", "lms.attempt.grade",
            "lms.report.export", "learning.outcomes.read", "elearning.discussion.moderate", "elearning.student.preview",
            "timekeeping.read", "timekeeping.teaching.read", "timekeeping.approve", "timekeeping.manage", "crm.contact.manage", "crm.activity.manage",
            "users.read", "users.manage", "users.activity.read", "audit.read", "audit.export", "support.ticket.manage");

    private static final List<ResourceDef> ALL = build();
    private static final Map<String, ActionDef> BY_REF = byRef();
    private static final Map<String, String> LABELS = labels();

    private ResourceCatalog() {
    }

    public static List<ResourceDef> all() {
        return ALL;
    }

    public static List<ResourceDef> of(Product product) {
        return ALL.stream().filter(resource -> resource.product() == product).toList();
    }

    public static Set<String> hidden() {
        return HIDDEN;
    }

    /** Every permission name that sits behind a switch. */
    public static Set<String> listedPermissions() {
        Set<String> names = new LinkedHashSet<>();
        for (ResourceDef resource : ALL) {
            for (ActionDef action : resource.actions()) {
                names.addAll(action.permissions());
            }
        }
        return names;
    }

    /** How a switch is written everywhere: {@code "lms.grade:view"}. */
    public static String ref(ResourceDef resource, ActionDef action) {
        return resource.code() + ":" + action.code();
    }

    /** Every switch by its reference, in catalog order. */
    public static Map<String, ActionDef> actionsByRef() {
        return BY_REF;
    }

    /** {@code null} when the reference names no switch. */
    public static String labelOf(String ref) {
        return LABELS.get(ref);
    }

    /** One switch may show several kinds of data; money wins over personal, both over normal. */
    public static DataClass dataClass(ActionDef action) {
        if (action.permissions().stream().anyMatch(MONEY::contains)) return DataClass.MONEY;
        return action.permissions().stream().anyMatch(PERSONAL::contains) ? DataClass.PERSONAL : DataClass.NORMAL;
    }

    /** The class of what one permission opens; used for charts and buttons, which name a permission. */
    public static DataClass dataClass(String permission) {
        return dataClass(new ActionDef("", "", List.of(permission)));
    }

    private static Map<String, String> labels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (ResourceDef resource : ALL) {
            for (ActionDef action : resource.actions()) {
                labels.put(ref(resource, action), resource.label() + " · " + action.label());
            }
        }
        return Collections.unmodifiableMap(labels);
    }

    private static Map<String, ActionDef> byRef() {
        Map<String, ActionDef> actions = new LinkedHashMap<>();
        for (ResourceDef resource : ALL) {
            for (ActionDef action : resource.actions()) {
                actions.put(ref(resource, action), action);
            }
        }
        return Collections.unmodifiableMap(actions);
    }

    private static List<ResourceDef> build() {
        List<ResourceDef> list = new ArrayList<>();
        add(list, Product.LMS, "lms.school", "Trường",
                action("view", "Xem", "lms.school.read"),
                action("create", "Thêm", "lms.school.create"),
                action("update", "Sửa", "lms.school.update"),
                action("archive", "Lưu trữ", "lms.school.archive"),
                action("activate", "Kích hoạt", "organization.school.activate"));
        add(list, Product.LMS, "lms.class", "Lớp",
                action("view", "Xem", "lms.class.read"),
                action("teachers", "Xem giáo viên phụ trách", "lms.class_teacher.read"),
                action("manage", "Thêm, sửa, gộp, xoá", "lms.class.manage"),
                action("enroll", "Xếp học sinh vào lớp", "lms.enrollment.manage"));
        add(list, Product.LMS, "lms.student_group", "Nhóm học sinh",
                action("view", "Xem", "lms.student_group.read"),
                action("create", "Thêm", "lms.student_group.create"),
                action("update", "Sửa", "lms.student_group.update"),
                action("delete", "Xoá", "lms.student_group.delete"));
        add(list, Product.LMS, "lms.student", "Học sinh",
                action("view", "Xem", "lms.student.read"),
                action("progress", "Xem tiến độ", "lms.progress.read"),
                action("manage", "Thêm, sửa, khoá", "lms.student.manage"));
        add(list, Product.LMS, "lms.schedule", "Lịch dạy",
                action("view", "Xem", "lms.schedule.read"),
                action("create", "Thêm", "lms.schedule.create"),
                action("update", "Sửa", "lms.schedule.update"),
                action("delete", "Xoá", "lms.schedule.delete"),
                action("import", "Nhập file", "lms.schedule.import"),
                action("publish", "Công bố", "lms.schedule.publish"),
                action("configure", "Cấu hình tiết học", "lms.schedule.manage"));
        add(list, Product.LMS, "lms.attendance", "Điểm danh",
                action("view", "Xem", "lms.attendance.read"),
                action("write", "Ghi", "lms.attendance.write"),
                action("export", "Xuất file", "lms.attendance.export"));
        add(list, Product.LMS, "lms.class_log", "Sổ đầu bài",
                action("view", "Xem", "lms.class_log.read"),
                action("report", "Xem bảng tổng hợp và yêu cầu mở lại", "lms.class_log.report.read"),
                action("write", "Ghi", "lms.class_log.write"),
                action("approve", "Duyệt", "lms.class_log.approve"));
        add(list, Product.LMS, "lms.grade", "Điểm",
                action("view", "Xem", "lms.grade.read"),
                action("write", "Nhập", "lms.grade.write"),
                action("finalize", "Chốt", "lms.grade.finalize"),
                action("export", "Xuất file", "lms.grade.export"));
        add(list, Product.LMS, "lms.assignment", "Bài tập",
                action("view", "Xem", "lms.assignment.read"),
                action("progress", "Xem tiến độ", "lms.assignment.progress.read"),
                action("create", "Tạo", "lms.assignment.create"),
                action("update", "Sửa", "lms.assignment.update"),
                action("delete", "Xoá", "lms.assignment.delete"),
                action("assign", "Giao", "lms.assignment.assign"),
                action("grade", "Chấm", "lms.attempt.grade"));
        add(list, Product.LMS, "lms.leaderboard", "Thi đua, XP, PET, sự kiện",
                action("manage", "Quản lý", "elearning.leaderboard.manage"));
        add(list, Product.LMS, "lms.discussion", "Thảo luận của học sinh",
                action("moderate", "Kiểm duyệt", "elearning.discussion.moderate"));
        add(list, Product.LMS, "lms.game", "Trò chơi lớp học",
                action("host", "Tổ chức", "lms.games.host"));
        add(list, Product.LMS, "lms.report", "Báo cáo đào tạo",
                action("view", "Xem", "lms.report.read"),
                action("export", "Xuất file", "lms.report.export"));
        add(list, Product.LMS, "lms.outcome", "Kết quả học tập, chứng nhận",
                action("view", "Xem", "learning.outcomes.read"),
                action("manage", "Quản lý", "learning.outcomes.manage"),
                action("issue", "Cấp chứng nhận", "learning.outcomes.issue_certificate"));
        add(list, Product.LMS, "lms.student_preview", "Xem như học sinh",
                action("use", "Dùng", "elearning.student.preview"));
        add(list, Product.LMS, "lms.overview", "Tổng quan đào tạo",
                action("view", "Xem", "lms.dashboard.read", "lms.scope.read", "lms.unit.read"));
        add(list, Product.LMS, "lms.standard", "Chuẩn học tập",
                action("view", "Xem", "learning.standards.read"),
                action("manage", "Quản lý", "learning.standards.manage"),
                action("launch", "Chạy", "learning.standards.launch"));
        add(list, Product.LMS, "lms.learner", "Việc của học sinh",
                action("schedule", "Xem lịch học", "lms.schedule.read_self"),
                action("assignment", "Xem bài tập", "elearning.assignment.read_self", "lms.assignment.read_self"),
                action("submit", "Nộp bài", "lms.assignment.submit"),
                action("quiz", "Làm quiz", "lms.quiz.play"),
                action("game", "Chơi trò chơi", "lms.games.play"),
                action("discuss", "Viết thảo luận", "elearning.discussion.write_self"),
                action("announcement", "Xem thông báo lớp", "elearning.announcement.read_self"),
                action("dashboard", "Xem trang chủ học sinh", "elearning.dashboard.read"));
        add(list, Product.CONTENT, "content.quiz", "Đề và câu hỏi",
                action("view", "Xem", "lms.quiz.read"),
                action("create", "Tạo, sửa", "lms.quiz.create"),
                action("publish", "Công bố", "lms.quiz.publish"));
        add(list, Product.CONTENT, "content.exercise", "Kho luyện tập",
                action("view", "Xem", "lms.exercise.read"),
                action("create", "Tạo", "lms.exercise.create"),
                action("update", "Sửa", "lms.exercise.update"),
                action("delete", "Xoá", "lms.exercise.delete"),
                action("assign", "Giao", "lms.exercise.assign"));
        add(list, Product.CONTENT, "content.resource", "Tài liệu",
                action("view", "Xem", "lms.resource.read"),
                action("create", "Tạo", "lms.resource.create"),
                action("update", "Sửa", "lms.resource.update"),
                action("delete", "Xoá", "lms.resource.delete"),
                action("share", "Chia sẻ", "lms.resource.share"));
        add(list, Product.CONTENT, "content.curriculum", "Chương trình, môn học, chủ đề tự ôn",
                action("view", "Xem", "curriculum.read", "lms.subject.read"),
                action("manage", "Thêm, sửa, xoá", "curriculum.manage", "lms.subject.manage"));
        add(list, Product.HRM, "hrm.self", "Công của chính mình",
                action("use", "Chấm công, xem công, gửi đơn", "timekeeping.self"));
        add(list, Product.HRM, "hrm.timekeeping", "Chấm công của nhân sự",
                action("view", "Xem", "timekeeping.read"),
                action("teaching", "Xem công tiết dạy", "timekeeping.teaching.read"),
                action("approve", "Duyệt đơn và công tiết dạy", "timekeeping.approve"),
                action("manage", "Sửa công, chốt kỳ, ngày nghỉ, cấu hình", "timekeeping.manage"));
        add(list, Product.CRM, "crm.school", "Trường tiềm năng",
                action("view", "Xem", "crm.school.read"),
                action("create", "Thêm", "crm.school.create"));
        add(list, Product.CRM, "crm.contact", "Liên hệ",
                action("manage", "Thêm, sửa, xoá", "crm.contact.manage"));
        add(list, Product.CRM, "crm.deal", "Cơ hội tuyển sinh",
                action("manage", "Thêm, sửa, xoá", "crm.deal.manage"));
        add(list, Product.CRM, "crm.activity", "Hoạt động chăm sóc",
                action("manage", "Thêm, sửa, xoá", "crm.activity.manage"));
        add(list, Product.CRM, "crm.handover", "Bàn giao sang đào tạo",
                action("approve", "Duyệt", "crm.handover.approve"));
        add(list, Product.CRM, "crm.analytics", "Số liệu, phân tích",
                action("view", "Xem", "crm.analytics.read"));
        add(list, Product.CMS, "cms.post", "Bài viết",
                action("create", "Tạo", "cms.posts.create"),
                action("update", "Sửa", "cms.posts.update"),
                action("delete", "Xoá", "cms.posts.delete"));
        add(list, Product.CMS, "cms.category", "Danh mục",
                action("create", "Tạo", "cms.categories.create"),
                action("update", "Sửa", "cms.categories.update"),
                action("delete", "Xoá", "cms.categories.delete"));
        add(list, Product.CMS, "cms.lifecycle", "Quy trình xuất bản",
                action("submit", "Gửi duyệt", "content.lifecycle.submit"),
                action("approve", "Duyệt", "content.lifecycle.approve"),
                action("publish", "Xuất bản", "content.lifecycle.publish"),
                action("archive", "Gỡ bài", "content.lifecycle.archive"),
                action("rollback", "Khôi phục bản cũ", "content.lifecycle.rollback"));
        add(list, Product.CMS, "cms.media", "Ảnh và tệp",
                action("upload", "Tải lên", "media.upload"),
                action("delete", "Xoá", "media.delete"));
        add(list, Product.CMS, "cms.seo", "Cấu hình SEO",
                action("manage", "Quản lý", "seo.manage"));
        add(list, Product.CMS, "cms.ai", "Viết bài bằng AI",
                action("use", "Dùng", "ai-content.use"));
        add(list, Product.CMS, "cms.crawler", "Thu thập dữ liệu web",
                action("manage", "Quản lý", "crawler.manage"));
        add(list, Product.CMS, "cms.disclosure", "Trang công khai thông tin",
                action("manage", "Quản lý", "public-disclosure.manage"));
        add(list, Product.AMS, "ams.asset", "Tài sản",
                action("view", "Xem sổ tài sản, chi tiết, lịch sử, ảnh, quét QR", "ams.asset.read"),
                action("manage", "Thêm, sửa, sửa hàng loạt, tải ảnh", "ams.asset.manage"),
                action("delete", "Xoá tài sản nhập nhầm", "ams.asset.delete"),
                action("export", "Xuất danh sách ra file", "ams.asset.export"));
        add(list, Product.AMS, "ams.lot", "Lô mua và nhập kho",
                action("view", "Xem lô mua", "ams.lot.read"),
                action("manage", "Nhập lô mua, nhập máy đang dùng, nhập số serial", "ams.lot.manage"));
        add(list, Product.AMS, "ams.label", "Tem QR",
                action("manage", "In tem, ghép tem với tài sản", "ams.label.manage"));
        add(list, Product.AMS, "ams.movement", "Bàn giao, luân chuyển, thu hồi",
                action("view", "Xem phiếu và biên bản", "ams.movement.read"),
                action("manage", "Lập phiếu, đổi trạng thái, ký biên bản", "ams.movement.manage"));
        add(list, Product.AMS, "ams.incident", "Sự cố và sửa chữa",
                action("view", "Xem sự cố", "ams.incident.read"),
                action("report", "Báo sự cố", "ams.incident.report"),
                action("resolve", "Ghi kết quả sửa, đóng sự cố", "ams.incident.resolve"));
        add(list, Product.AMS, "ams.inventory", "Kiểm kê",
                action("view", "Xem đợt kiểm kê và chênh lệch", "ams.inventory.read"),
                action("run", "Mở đợt, quét trên điện thoại, kết thúc đợt", "ams.inventory.run"));
        add(list, Product.AMS, "ams.site", "Trường và phòng máy",
                action("view", "Xem trường, phòng, sơ đồ phòng máy", "ams.site.read"),
                action("manage", "Thêm, sửa phòng", "ams.site.manage"),
                action("delete", "Xoá phòng", "ams.site.delete"));
        add(list, Product.AMS, "ams.contract", "Hợp đồng",
                action("view", "Xem hợp đồng (chưa gồm số tiền)", "ams.contract.read"),
                action("manage", "Thêm, sửa, tải văn bản hợp đồng", "ams.contract.manage"),
                action("delete", "Xoá hợp đồng", "ams.contract.delete"));
        add(list, Product.AMS, "ams.cost", "Giá đầu tư",
                action("view", "Xem giá mua, đơn giá, tổng tiền lô, giá trị còn lại, phí hợp đồng", "ams.cost.read"),
                action("edit", "Sửa giá mua và các số tiền", "ams.cost.edit"));
        add(list, Product.AMS, "ams.depreciation", "Khấu hao",
                action("view", "Xem bảng khấu hao theo kỳ", "ams.depreciation.read"),
                action("close", "Chốt kỳ khấu hao", "ams.depreciation.close"),
                action("export", "Xuất file, liên kết Google Sheets", "ams.depreciation.export"));
        add(list, Product.AMS, "ams.chart", "Biểu đồ",
                action("status", "Tình trạng tài sản, tiến độ đưa trường vào sổ", "ams.chart.status"),
                action("cost", "Biểu đồ tiền: giá trị còn lại, tổng đầu tư", "ams.chart.cost"));
        add(list, Product.AMS, "ams.settings", "Thiết lập",
                action("manage", "Danh mục, quy tắc, mẫu biên bản", "ams.settings.manage"),
                action("activity", "Xem nhật ký hoạt động của AMS", "ams.activity.read"));
        add(list, Product.PLATFORM, "platform.account", "Tài khoản",
                action("view", "Xem", "users.read"),
                action("manage", "Tạo, sửa, khoá, đặt lại mật khẩu", "users.manage"));
        add(list, Product.PLATFORM, "platform.login_log", "Nhật ký đăng nhập",
                action("view", "Xem", "users.activity.read"));
        add(list, Product.PLATFORM, "platform.role", "Vai trò và quyền",
                action("view", "Xem", "rbac.role.read", "rbac.permission.read", "rbac.assignment.read"),
                action("assign", "Cấp, thu hồi vai trò", "rbac.role.assign"),
                action("manage", "Tạo, sửa vai trò và nhóm", "rbac.role.manage"));
        add(list, Product.PLATFORM, "platform.audit", "Nhật ký hệ thống",
                action("view", "Xem", "audit.read"),
                action("export", "Xuất file", "audit.export"),
                action("hold", "Giữ bản ghi", "audit.manage"));
        add(list, Product.PLATFORM, "platform.notification", "Thông báo",
                action("view", "Xem", "notifications.read"),
                action("send", "Gửi", "notification.campaign.send"),
                action("manage", "Quản lý", "notifications.manage"));
        add(list, Product.PLATFORM, "platform.support", "Câu hỏi hỗ trợ",
                action("manage", "Xử lý", "support.ticket.manage"));
        add(list, Product.PLATFORM, "platform.config", "Cấu hình hệ thống",
                action("view", "Xem", "platform.read"),
                action("update", "Sửa", "operations.manage"));
        add(list, Product.PLATFORM, "platform.connector", "Kết nối hệ thống ngoài",
                action("view", "Xem", "enterprise.connectors.read"),
                action("update", "Sửa", "enterprise.connectors.manage"),
                action("sync", "Đồng bộ", "enterprise.connectors.sync"));
        add(list, Product.PLATFORM, "platform.api_key", "Khoá API",
                action("manage", "Quản lý", "api-keys.manage"));
        add(list, Product.PLATFORM, "platform.inbox", "Hộp thư của mình",
                action("view", "Xem", "lms.notification.read"),
                action("configure", "Tuỳ chọn thông báo", "lms.notification.preferences.update"));
        add(list, Product.PLATFORM, "platform.self", "Tài khoản của chính mình",
                action("view", "Xem hồ sơ", "account.self.read", "profile.self"),
                action("update", "Sửa hồ sơ", "account.self.update"),
                action("password", "Đổi mật khẩu", "account.self.password.change"),
                action("recovery", "Đổi email khôi phục", "account.self.recovery_email.update"),
                action("sessions", "Xem phiên đăng nhập", "account.self.sessions.read"));
        add(list, Product.PLATFORM, "platform.portal", "Cổng làm việc",
                action("admin", "Cổng quản trị", "admin.workspace.access"),
                action("teacher", "Cổng giáo viên", "teacher.workspace.access"),
                action("student", "Cổng học sinh", "student.workspace.access"),
                action("crm", "Cổng CRM", "crm.workspace.access"),
                action("ams", "Cổng tài sản IT", "ams.workspace.access"));
        return List.copyOf(list);
    }

    private static ActionDef action(String code, String label, String... permissions) {
        return new ActionDef(code, label, List.of(permissions));
    }

    private static void add(List<ResourceDef> list, Product product, String code, String label, ActionDef... actions) {
        list.add(new ResourceDef(product, code, label, List.of(actions)));
    }
}
