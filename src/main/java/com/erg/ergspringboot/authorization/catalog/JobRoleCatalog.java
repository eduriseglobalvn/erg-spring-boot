package com.erg.ergspringboot.authorization.catalog;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The company's job titles and the role behind each. The titles that ran before the access console point at
 * {@link BusinessRoleCatalog}; the others are defined here ({@link #consoleRoles()}) as explicit permission lists,
 * pinned by a snapshot: a new permission never enters one of them by a rule. {@link BusinessRoleSynchronizer} writes
 * both kinds to {@code roles}. Console roles are given only through the access console, which knows their scope
 * rules; the older account screens neither list nor assign them.
 */
public final class JobRoleCatalog {

    /** {@code scopeTypes}: where a grant of this role may be placed (names of {@code user_role_assignments.scope_type}). */
    public record JobRole(BusinessRole role, String position, List<String> scopeTypes) {
    }

    public static final String ACCOUNTANT = "role_job_accountant";
    public static final String CENTER_MANAGER = "role_job_center_manager";
    public static final String SEO = "role_job_seo";
    public static final String SEO_MANAGER = "role_job_seo_manager";
    public static final String IT_SOFTWARE = "role_job_it_software";

    public static final String PARTNER_PRINCIPAL = "role_job_partner_principal";

    /** Ids of the roles made in the console start with this; {@code roles.id} is varchar(36). */
    public static final String CUSTOM_ROLE_PREFIX = "role_c_";

    private static final List<String> TENANT = List.of("TENANT");

    private static final BusinessRole ACCOUNTANT_ROLE = new BusinessRole(ACCOUNTANT, "accountant", "Kế toán",
            "Xem chấm công, bảng công và công tiết dạy; xem báo cáo đào tạo; xem tài sản và chạy, chốt khấu hao.",
            List.of("Xem chấm công, bảng công, công tiết dạy", "Xem trường, lớp, lịch dạy và xuất báo cáo đào tạo",
                    "Xem tài sản, giá trị; chạy và chốt khấu hao", "Xem số liệu CRM"),
            List.of("Sửa công, chốt kỳ công", "Xem điểm, bài làm, hồ sơ học sinh", "Quản lý tài khoản"), false, Set.of(
            "account.self.password.change", "account.self.read", "account.self.recovery_email.update",
            "account.self.sessions.read", "account.self.update", "admin.workspace.access", "ams.read",
            "ams.asset.export", "ams.asset.read", "ams.chart.cost", "ams.chart.status", "ams.contract.read",
            "ams.cost.read", "ams.depreciation.close", "ams.depreciation.export", "ams.depreciation.read",
            "ams.incident.read", "ams.inventory.read", "ams.lot.read", "ams.movement.read", "ams.site.read",
            "ams.workspace.access", "crm.analytics.read", "crm.school.read", "crm.workspace.access",
            "lms.class.read", "lms.class_teacher.read", "lms.dashboard.read", "lms.report.export", "lms.report.read", "lms.schedule.read",
            "lms.school.read", "lms.scope.read", "lms.unit.read", "profile.self", "timekeeping.read",
            "timekeeping.self", "timekeeping.teaching.read"));

    private static final BusinessRole CENTER_MANAGER_ROLE = new BusinessRole(CENTER_MANAGER, "center.manager",
            "Quản lý trung tâm",
            "Điều hành việc đào tạo trong trung tâm được giao, duyệt đơn chấm công, quản lý tài khoản giáo viên và học sinh.",
            List.of("Sửa thông tin trường; thêm, sửa, gộp lớp; thêm, sửa, khoá học sinh", "Xếp và công bố lịch dạy",
                    "Ghi và xuất điểm danh; duyệt sổ đầu bài; chốt và xuất điểm", "Duyệt đơn chấm công và công tiết dạy",
                    "Tạo, khoá tài khoản giáo viên, học sinh; gửi thông báo"),
            List.of("Thêm hoặc lưu trữ trường", "Nhập điểm thay giáo viên", "Sửa học liệu",
                    "Sửa công và cấu hình chấm công", "Mọi thứ ngoài trung tâm mình"), false, Set.of(
            "account.self.password.change", "account.self.read", "account.self.recovery_email.update",
            "account.self.sessions.read", "account.self.update", "admin.workspace.access", "ams.asset.read",
            "ams.chart.status", "ams.contract.read", "ams.incident.read", "ams.incident.report",
            "ams.movement.read", "ams.site.read",
            "ams.workspace.access", "content.resource.read", "crm.analytics.read", "crm.school.read",
            "crm.workspace.access", "curriculum.read", "documents.read", "elearning.discussion.moderate",
            "elearning.leaderboard.manage", "elearning.student.preview", "learning.outcomes.read",
            "lms.assignment.progress.read", "lms.assignment.read", "lms.attendance.export", "lms.attendance.read",
            "lms.attendance.write", "lms.class.manage", "lms.class.read", "lms.class_teacher.read", "lms.class_log.approve",
            "lms.class_log.read", "lms.class_log.report.read", "lms.dashboard.read", "lms.enrollment.manage", "lms.exercise.read",
            "lms.grade.export", "lms.grade.finalize", "lms.grade.read", "lms.notification.read", "lms.progress.read",
            "lms.quiz.read", "lms.report.export", "lms.report.read", "lms.resource.read", "lms.schedule.create",
            "lms.schedule.delete", "lms.schedule.import", "lms.schedule.publish", "lms.schedule.read",
            "lms.schedule.read_self", "lms.schedule.update", "lms.school.read", "lms.school.update",
            "lms.scope.read", "lms.student.manage", "lms.student.read", "lms.student_group.create",
            "lms.student_group.delete", "lms.student_group.read", "lms.student_group.update", "lms.subject.read",
            "lms.unit.read", "notification.campaign.send", "notifications.read", "profile.self",
            "rbac.assignment.read", "rbac.permission.read", "rbac.role.assign", "rbac.role.read",
            "support.ticket.manage", "timekeeping.approve", "timekeeping.read", "timekeeping.self", "timekeeping.teaching.read", "users.manage",
            "users.read"));

    private static final BusinessRole SEO_ROLE = new BusinessRole(SEO, "seo.editor", "SEO",
            "Viết và sửa bài, danh mục cho website, gửi duyệt; không tự xuất bản.",
            List.of("Viết, sửa bài và danh mục", "Tải ảnh, dùng AI viết bài", "Gửi duyệt", "Xem số liệu"),
            List.of("Duyệt, xuất bản, gỡ, xoá bài", "Cấu hình SEO chung"), false, Set.of(
            "account.self.password.change", "account.self.read", "account.self.recovery_email.update",
            "account.self.sessions.read", "account.self.update", "ai-content.use", "cms.categories.create",
            "cms.categories.update", "cms.posts.create", "cms.posts.update", "content.lifecycle.submit",
            "crm.analytics.read", "crm.school.read", "crm.workspace.access", "media.upload", "profile.self", "timekeeping.self"));

    private static final BusinessRole SEO_MANAGER_ROLE = new BusinessRole(SEO_MANAGER, "seo.manager", "Quản lý SEO",
            "Mọi việc của SEO, thêm duyệt, xuất bản, gỡ, xoá bài và cấu hình SEO.",
            List.of("Mọi việc của SEO", "Duyệt, xuất bản, gỡ, khôi phục, xoá bài", "Cấu hình SEO, thu thập dữ liệu web",
                    "Trang công khai thông tin"),
            List.of("Mọi thứ ngoài website"), false, Set.of(
            "account.self.password.change", "account.self.read", "account.self.recovery_email.update",
            "account.self.sessions.read", "account.self.update", "ai-content.use", "cms.categories.create",
            "cms.categories.delete", "cms.categories.update", "cms.posts.create", "cms.posts.delete",
            "cms.posts.update", "content.lifecycle.approve", "content.lifecycle.archive",
            "content.lifecycle.publish", "content.lifecycle.rollback", "content.lifecycle.submit", "crawler.manage",
            "crm.analytics.read", "crm.school.read", "crm.workspace.access", "media.delete", "media.upload", "profile.self",
            "public-disclosure.manage", "seo.manage", "timekeeping.self"));

    private static final BusinessRole IT_SOFTWARE_ROLE = new BusinessRole(IT_SOFTWARE, "it.software", "IT phần mềm",
            "Xem dữ liệu đào tạo để tìm lỗi, trả lời câu hỏi hỗ trợ, xem nhật ký và sửa kết nối hệ thống ngoài.",
            List.of("Xem dữ liệu đào tạo và học liệu", "Xem như học sinh", "Trả lời câu hỏi hỗ trợ",
                    "Xem tài khoản, nhật ký đăng nhập, nhật ký hệ thống", "Sửa kết nối hệ thống ngoài"),
            List.of("Sửa dữ liệu đào tạo", "Cấp quyền", "Đặt lại mật khẩu, khoá tài khoản"), false, Set.of(
            "account.self.password.change", "account.self.read", "account.self.recovery_email.update",
            "account.self.sessions.read", "account.self.update", "admin.workspace.access", "ams.read",
            "ams.activity.read", "ams.asset.read", "ams.chart.status", "ams.contract.read", "ams.incident.read",
            "ams.inventory.read", "ams.lot.read", "ams.movement.read", "ams.site.read",
            "ams.workspace.access", "audit.read", "content.resource.read", "curriculum.read", "documents.read",
            "elearning.student.preview", "enterprise.connectors.manage", "enterprise.connectors.read",
            "enterprise.connectors.sync", "learning.outcomes.read", "lms.assignment.progress.read",
            "lms.assignment.read", "lms.attendance.read", "lms.class.read", "lms.class_teacher.read", "lms.class_log.read", "lms.class_log.report.read",
            "lms.dashboard.read", "lms.exercise.read", "lms.grade.read", "lms.notification.read",
            "lms.progress.read", "lms.quiz.read", "lms.report.read", "lms.resource.read", "lms.schedule.read",
            "lms.schedule.read_self", "lms.school.read", "lms.scope.read", "lms.student.read",
            "lms.student_group.read", "lms.subject.read", "lms.unit.read", "notifications.read", "platform.read",
            "profile.self", "rbac.assignment.read", "rbac.permission.read", "rbac.role.read",
            "support.ticket.manage", "timekeeping.self", "users.activity.read", "users.read"));

    private static final BusinessRole PARTNER_PRINCIPAL_ROLE = new BusinessRole(PARTNER_PRINCIPAL, "partner.principal",
            "Hiệu trưởng trường liên kết",
            "Xem việc học của trường mình: lớp, học sinh, lịch dạy, điểm danh, sổ đầu bài, điểm, bài tập, báo cáo.",
            List.of("Xem lớp, học sinh, lịch dạy, điểm danh, sổ đầu bài của trường mình", "Xem và xuất điểm, báo cáo",
                    "Xem bài tập đã giao và tiến độ", "Nhận thông báo"),
            List.of("Thêm, sửa, xoá dữ liệu", "Xem đề, câu hỏi, học liệu", "Xem tài khoản, chấm công, phân quyền, nhật ký",
                    "Xem trường khác, CRM, website, tài sản IT"), false, Set.of(
            "account.self.password.change", "account.self.read", "account.self.sessions.read", "account.self.update",
            "admin.workspace.access", "learning.outcomes.read", "lms.assignment.progress.read", "lms.assignment.read",
            "lms.attendance.read", "lms.class.read", "lms.class_teacher.read", "lms.class_log.read", "lms.class_log.report.read",
            "lms.dashboard.read", "lms.grade.export",
            "lms.grade.read", "lms.notification.read", "lms.progress.read", "lms.report.export", "lms.report.read",
            "lms.schedule.read", "lms.school.read", "lms.scope.read", "lms.student.read", "lms.student_group.read",
            "lms.subject.read", "lms.unit.read", "notifications.read", "profile.self"));

    private static final List<JobRole> ALL = List.of(
            running(BusinessRoleCatalog.SUPER_ADMIN, "Admin hệ thống", TENANT),
            running(BusinessRoleCatalog.DIRECTOR, "Giám đốc", TENANT),
            new JobRole(ACCOUNTANT_ROLE, "Kế toán", TENANT),
            // Never tenant-wide: this role is the reason grants carry a scope.
            new JobRole(CENTER_MANAGER_ROLE, "Quản lý trung tâm", List.of("CENTER", "SCHOOL")),
            running(BusinessRoleCatalog.PDT, "Quản lý đào tạo", TENANT),
            new JobRole(PARTNER_PRINCIPAL_ROLE, "Hiệu trưởng trường liên kết", List.of("SCHOOL")),
            running(BusinessRoleCatalog.TEACHER, "Giáo viên", List.of("SCHOOL", "CLASS")),
            running(BusinessRoleCatalog.STUDENT, "Học sinh", List.of("CLASS")),
            new JobRole(SEO_ROLE, "SEO", TENANT),
            new JobRole(SEO_MANAGER_ROLE, "Quản lý SEO", TENANT),
            running(BusinessRoleCatalog.AMS_STAFF, "IT phần cứng", TENANT),
            new JobRole(IT_SOFTWARE_ROLE, "IT phần mềm", TENANT),
            running(BusinessRoleCatalog.ADMISSIONS, "Tuyển sinh", TENANT),
            running(BusinessRoleCatalog.OPERATIONS, "Vận hành", TENANT),
            running(BusinessRoleCatalog.AMS_MANAGER, "Quản lý tài sản IT", TENANT),
            running(BusinessRoleCatalog.AMS_ADMIN, "Quản trị tài sản IT", TENANT));

    private static final Set<String> CONSOLE_ROLE_IDS =
            consoleRoles().stream().map(BusinessRole::id).collect(Collectors.toUnmodifiableSet());

    private JobRoleCatalog() {
    }

    /** Every job title in display order. */
    public static List<JobRole> all() {
        return ALL;
    }

    /** The roles that exist only since the access console: everything not in {@link BusinessRoleCatalog}. */
    public static List<BusinessRole> consoleRoles() {
        return ALL.stream().map(JobRole::role).filter(role -> !BusinessRoleCatalog.all().contains(role)).toList();
    }

    /** True for a console role or a custom role: only the access console may list or grant it. */
    public static boolean isConsoleOnly(String roleId) {
        return roleId != null && (roleId.startsWith(CUSTOM_ROLE_PREFIX) || CONSOLE_ROLE_IDS.contains(roleId));
    }

    public static Optional<JobRole> find(String roleId) {
        return ALL.stream().filter(job -> job.role().id().equals(roleId)).findFirst();
    }

    private static JobRole running(String roleId, String position, List<String> scopeTypes) {
        BusinessRole role = BusinessRoleCatalog.all().stream().filter(candidate -> candidate.id().equals(roleId))
                .findFirst().orElseThrow(() -> new IllegalStateException("Unknown business role " + roleId));
        return new JobRole(role, position, scopeTypes);
    }
}
