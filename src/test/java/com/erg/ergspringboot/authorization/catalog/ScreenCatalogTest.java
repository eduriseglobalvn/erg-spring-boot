package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Portal;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Screen;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScreenCatalogTest {

    @Test
    void everyNameOnAScreenIsInThePermissionCatalog() {
        for (Portal portal : Portal.values()) assertKnown(portal.name(), portal.gate());
        for (Screen screen : ScreenCatalog.all()) {
            assertThat(screen.open()).as(screen.code()).isNotEmpty();
            screen.open().forEach(name -> assertKnown(screen.code(), name));
            screen.requires().forEach(names -> names.forEach(name -> assertKnown(screen.code(), name)));
            screen.buttons().forEach(button -> {
                assertKnown(screen.code() + "/" + button.code(), button.permission());
                button.also().forEach(name -> assertKnown(screen.code() + "/" + button.code(), name));
            });
            screen.widgets().forEach(widget -> assertKnown(widget.code(), widget.permission()));
        }
    }

    @Test
    void codesAreStableAndUnique() {
        List<String> codes = new ArrayList<>(ScreenCatalog.all().stream().map(Screen::code).toList());
        ScreenCatalog.all().forEach(screen -> screen.widgets().forEach(widget -> {
            assertThat(widget.code()).startsWith(screen.code() + ".");
            codes.add(widget.code());
        }));
        assertThat(codes).doesNotHaveDuplicates().allMatch(code -> code.matches("[a-z]+(\\.[a-z0-9_]+)+"));
        for (Screen screen : ScreenCatalog.all()) {
            assertThat(screen.code()).startsWith(screen.portal().name().toLowerCase() + ".");
            assertThat(screen.path()).startsWith("/");
            assertThat(screen.buttons()).extracting(ScreenCatalog.Button::code).doesNotHaveDuplicates();
        }
    }

    /**
     * The portals shut a page that is known here and not open to the caller, so these must be the frontend's own route
     * paths, letter by letter (erg-system: src/routes/portals). Change both sides together.
     */
    @Test
    void knownPathsAreTheFrontendRoutes() {
        assertThat(ScreenCatalog.knownPaths()).containsExactly(
                "/admin", "/admin/access", "/admin/calendar", "/admin/chat", "/admin/content/quiz-bank", "/admin/content/resources",
                "/admin/discussion", "/admin/employees", "/admin/employees/access-logs",
                "/admin/employees/teaching-hours", "/admin/employees/timekeeping",
                "/admin/employees/timekeeping-settings", "/admin/employees/timesheet",
                "/admin/integrations/enterprise-connectors", "/admin/leaderboard", "/admin/learning-outcomes",
                "/admin/notifications", "/admin/schools/class-teachers", "/admin/schools/list",
                "/admin/schools/reports", "/admin/schools/scores", "/admin/schools/students", "/admin/self-practice",
                "/admin/settings/audit-log", "/admin/support", "/admin/training/lesson-reports", "/ams",
                "/ams/activity-log", "/ams/assets", "/ams/audit", "/ams/catalog", "/ams/contracts",
                "/ams/depreciation", "/ams/investment", "/ams/labels", "/ams/lots/new", "/ams/maintenance", "/ams/minutes",
                "/ams/movements", "/ams/onboard", "/ams/roles", "/ams/schools", "/ams/sheets", "/ams/timekeeping",
                "/teacher/attendance", "/teacher/calendar", "/teacher/class-log", "/teacher/discussion",
                "/teacher/games", "/teacher/home", "/teacher/homework/assign", "/teacher/homework/class",
                "/teacher/homework/exercise-bank", "/teacher/homework/progress", "/teacher/homework/student-groups",
                "/teacher/leaderboard", "/teacher/notifications", "/teacher/reports", "/teacher/score",
                "/teacher/timekeeping");
    }

    /** /student is the students' own home; the teacher screen that borrows it must not close it to them. */
    @Test
    void aPageOfAPortalWithoutScreensIsNotDecidedHere() {
        assertThat(ScreenCatalog.all()).extracting(Screen::path).contains("/student");
        assertThat(ScreenCatalog.knownPaths()).doesNotContain("/student");
    }

    @Test
    void thePartnerPrincipalOpensOnlyReadScreensOfTheAdminPortal() {
        var principal = JobRoleCatalog.find(JobRoleCatalog.PARTNER_PRINCIPAL).orElseThrow().role().permissions();
        List<Screen> open = ScreenCatalog.openTo(principal);

        assertThat(open).extracting(Screen::code).containsExactlyInAnyOrder("admin.home", "admin.schedule", "admin.inbox",
                "admin.schools", "admin.students", "admin.class_teachers", "admin.training_monitor", "admin.class_scores",
                "admin.lesson_reports", "admin.outcomes");
        assertThat(open.stream().flatMap(screen -> screen.buttons().stream()).map(ScreenCatalog.Button::permission)
                .filter(principal::contains)).containsExactlyInAnyOrder("lms.report.export", "lms.grade.export");
    }

    /** The endpoint takes the attendance right since every older role that holds it read the same periods through the class log. */
    @Test
    void readingAttendanceGaveTheDaysPeriodsToNobodyNew() {
        for (BusinessRole role : BusinessRoleCatalog.all()) {
            if (!PermissionUmbrellas.holds(role.permissions(), "lms.attendance.read")) continue;
            assertThat(PermissionUmbrellas.holds(role.permissions(), "lms.class_log.read")).as(role.id()).isTrue();
        }
    }

    @Test
    void rolesThatOnlyLookSeeTheScreenWithoutItsButtons() {
        Set<String> principal = JobRoleCatalog.find(JobRoleCatalog.PARTNER_PRINCIPAL).orElseThrow().role().permissions();
        Set<String> accountant = JobRoleCatalog.find(JobRoleCatalog.ACCOUNTANT).orElseThrow().role().permissions();

        assertThat(screen("admin.class_teachers").openTo(principal)).isTrue();
        assertThat(screen("admin.class_teachers").buttons()).noneMatch(button -> button.openTo(principal));
        assertThat(screen("admin.lesson_reports").openTo(principal)).isTrue();
        assertThat(screen("admin.lesson_reports").buttons()).noneMatch(button -> button.openTo(principal));
        assertThat(screen("admin.teaching_hours").openTo(accountant)).isTrue();
        assertThat(screen("admin.teaching_hours").buttons()).noneMatch(button -> button.openTo(accountant));
        assertThat(screen("admin.home").widgets()).as("the activity read refuses the accountant").noneMatch(widget -> widget.openTo(accountant));
        assertThat(screen("admin.home").widgets()).allMatch(widget -> widget.openTo(principal));
    }

    @Test
    void savingAttendanceNeedsTheClassLogToo() {
        Set<String> marks = Set.of("teacher.workspace.access", "lms.class.read", "lms.attendance.read", "lms.attendance.write");
        Set<String> both = Set.of("teacher.workspace.access", "lms.class.read", "lms.attendance.read", "lms.attendance.write",
                "lms.class_log.read", "lms.class_log.write");
        assertThat(screen("teacher.attendance").openTo(marks)).isTrue();
        assertThat(screen("teacher.attendance").buttons()).noneMatch(button -> button.openTo(marks)).allMatch(button -> button.openTo(both));
    }

    private static Screen screen(String code) {
        return ScreenCatalog.all().stream().filter(screen -> screen.code().equals(code)).findFirst().orElseThrow();
    }

    private static void assertKnown(String where, String permission) {
        assertThat(PermissionCatalog.kindOf(permission)).as("%s names %s", where, permission).isPresent();
    }
}
