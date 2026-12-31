package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Portal;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Screen;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScreenCatalogTest {

    @Test
    void everyNameOnAScreenIsInThePermissionCatalog() {
        for (Portal portal : Portal.values()) assertKnown(portal.name(), portal.gate());
        for (Screen screen : ScreenCatalog.all()) {
            assertThat(screen.open()).as(screen.code()).isNotEmpty();
            screen.open().forEach(name -> assertKnown(screen.code(), name));
            screen.buttons().forEach(button -> assertKnown(screen.code() + "/" + button.code(), button.permission()));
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

    private static void assertKnown(String where, String permission) {
        assertThat(PermissionCatalog.kindOf(permission)).as("%s names %s", where, permission).isPresent();
    }
}
