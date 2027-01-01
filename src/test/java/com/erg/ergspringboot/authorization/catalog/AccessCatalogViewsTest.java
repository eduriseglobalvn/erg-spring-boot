package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.CatalogView;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleActionView;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleDetail;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleProductView;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleResourceView;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleSummary;
import java.util.List;
import org.junit.jupiter.api.Test;

class AccessCatalogViewsTest {

    @Test
    void catalogListsEveryProductWithItsSwitches() {
        CatalogView catalog = AccessCatalogViews.catalog();

        assertThat(catalog.products()).extracting(AccessCatalogViews.ProductView::code)
                .containsExactly("LMS", "CONTENT", "HRM", "CRM", "CMS", "AMS", "PLATFORM");
        assertThat(catalog.products()).allSatisfy(product -> assertThat(product.resources()).isNotEmpty());
        assertThat(catalog.scopeTypes()).extracting(AccessCatalogViews.ScopeTypeView::code)
                .containsExactly("TENANT", "CENTER", "SCHOOL", "CLASS");
    }

    @Test
    void rolesComeInJobTitleOrderWithTheirStatus() {
        List<RoleSummary> roles = JobRoleCatalog.all().stream()
                .map(job -> AccessCatalogViews.summary(AccessRole.builtIn(job), 0)).toList();

        assertThat(roles).extracting(RoleSummary::label).isEqualTo(roles.stream().map(RoleSummary::position).toList())
                .contains("Admin hệ thống", "Quản lý đào tạo", "IT phần cứng").doesNotContain("Quản trị", "Phòng đào tạo", "Nhân viên IT");
        assertThat(roles).extracting(RoleSummary::shortLabel).contains("Quản trị", "Nhân viên IT");
        assertThat(roles).extracting(RoleSummary::position).startsWith("Admin hệ thống", "Giám đốc", "Kế toán",
                "Quản lý trung tâm", "Quản lý đào tạo", "Hiệu trưởng trường liên kết", "Giáo viên", "Học sinh",
                "SEO", "Quản lý SEO", "IT phần cứng",
                "IT phần mềm");
        RoleSummary admin = roles.get(0);
        assertThat(admin.kind()).isEqualTo("LOCKED");
        assertThat(admin.enabledActions()).isEqualTo(admin.totalActions());
        assertThat(roles).allSatisfy(role -> assertThat(role.status()).isEqualTo("ACTIVE"));
        assertThat(roles).filteredOn(role -> !role.id().equals(BusinessRoleCatalog.SUPER_ADMIN))
                .allSatisfy(role -> {
                    assertThat(role.kind()).isEqualTo("BUILT_IN");
                    assertThat(role.enabledActions()).isPositive().isLessThan(role.totalActions());
                });
    }

    @Test
    void directorSeesGradesButCannotEnterOrFinaliseThem() {
        RoleDetail director = detail(BusinessRoleCatalog.DIRECTOR);

        assertThat(action(director, "LMS", "lms.grade", "view").enabled()).isTrue();
        assertThat(action(director, "LMS", "lms.grade", "export").enabled()).isTrue();
        assertThat(action(director, "LMS", "lms.grade", "write").enabled()).isFalse();
        assertThat(action(director, "LMS", "lms.grade", "finalize").enabled()).isFalse();
        assertThat(action(director, "HRM", "hrm.timekeeping", "approve").enabled()).isTrue();
        assertThat(action(director, "HRM", "hrm.timekeeping", "manage").enabled()).isFalse();
        assertThat(product(director, "CMS").enabledActions()).isZero();
        assertThat(director.role().exclusive()).isTrue();
    }

    @Test
    void aSwitchWithSeveralPermissionsNeedsAllOfThem() {
        RoleDetail student = detail(BusinessRoleCatalog.STUDENT);

        // Students may change their password but hold neither account.self.read nor profile.self.
        assertThat(action(student, "PLATFORM", "platform.self", "password").enabled()).isTrue();
        assertThat(action(student, "PLATFORM", "platform.self", "view").enabled()).isFalse();
        assertThat(action(student, "PLATFORM", "platform.portal", "student").enabled()).isTrue();
        assertThat(action(student, "PLATFORM", "platform.portal", "admin").enabled()).isFalse();
    }

    @Test
    void umbrellaPermissionsAreReportedBesideTheSwitches() {
        assertThat(detail(BusinessRoleCatalog.SUPER_ADMIN).otherPermissions())
                .containsExactly("*");
        assertThat(detail(JobRoleCatalog.SEO).otherPermissions()).isEmpty();
    }

    private static RoleDetail detail(String roleId) {
        return AccessCatalogViews.detail(AccessRole.builtIn(JobRoleCatalog.find(roleId).orElseThrow()), 0);
    }

    private static RoleProductView product(RoleDetail role, String product) {
        return role.products().stream().filter(view -> view.code().equals(product)).findFirst().orElseThrow();
    }

    private static RoleActionView action(RoleDetail role, String product, String resource, String action) {
        RoleResourceView view = product(role, product).resources().stream()
                .filter(candidate -> candidate.code().equals(resource)).findFirst().orElseThrow();
        return view.actions().stream().filter(candidate -> candidate.code().equals(action)).findFirst().orElseThrow();
    }
}
