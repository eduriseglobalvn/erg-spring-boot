package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PermissionUmbrellasTest {

    /** A list of quoted permission names on one line, the way every endpoint rule is written. */
    private static final Pattern NAMES = Pattern.compile("(?:[\"'][a-z_]+(?:\\.[a-z_]+)+[\"']\\s*,\\s*)+[\"'](?:[a-z_]+(?:\\.[a-z_]+)+|\\*)[\"']");
    private static final Pattern NAME = Pattern.compile("[\"']([a-z_]+(?:\\.[a-z_]+)+)[\"']");

    /** Listed beside a wide name because either right opens the door, not because the wide name stands for them. */
    private static final Set<String> SEPARATE_RIGHTS = Set.of("timekeeping.manage", "timekeeping.approve",
            "lms.assignment.submit", "content.lifecycle.manage", "content.manage", "lms.manage", "content.resource.read",
            "ams.read", "ams.manage", "ams.delete", "ams.finance", "ams.admin");

    @Test
    void everythingAnEndpointAcceptsAWideNameForIsCovered() throws IOException {
        Map<String, Set<String>> missing = new TreeMap<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.toString().replace('\\', '/').contains("/authorization/catalog/"))
                    .filter(path -> !path.endsWith("PrincipalDerived.java")).toList()) {
                Matcher lists = NAMES.matcher(Files.readString(file));
                while (lists.find()) {
                    Set<String> names = new HashSet<>();
                    Matcher name = NAME.matcher(lists.group());
                    while (name.find()) names.add(name.group(1));
                    for (String wide : List.of("lms.manage", "content.manage",
                            "ams.read", "ams.manage", "ams.delete", "ams.finance", "ams.admin")) {
                        if (!names.contains(wide)) continue;
                        // Sheet links: closing a period opens the route, the service then asks for the export right too.
                        if (wide.equals("ams.admin") && names.contains("ams.finance")) continue;
                        names.stream().filter(other -> !SEPARATE_RIGHTS.contains(other))
                                .filter(other -> !PermissionUmbrellas.all().get(wide).contains(other))
                                .forEach(other -> missing.computeIfAbsent(wide, key -> new TreeSet<>()).add(other));
                    }
                }
            }
        }
        assertThat(missing).as("switching one of these off would leave the wide name opening the door").isEmpty();
    }

    @Test
    void coveredNamesAreSwitchesAndWideNamesAreNot() {
        PermissionUmbrellas.all().forEach((wide, covered) -> {
            assertThat(ResourceCatalog.hidden()).contains(wide);
            assertThat(ResourceCatalog.listedPermissions()).containsAll(covered);
        });
    }

    @Test
    void takingOneNameAwayReplacesTheWideNameByTheRest() {
        Set<String> left = PermissionUmbrellas.without(Set.of("content.resource.read", "lms.grade.read"), "lms.resource.read");

        assertThat(left).containsExactly("lms.grade.read");
        Set<String> training = PermissionUmbrellas.without(Set.of("lms.manage"), "lms.grade.read");
        assertThat(training).doesNotContain("lms.manage", "lms.grade.read").contains("lms.grade.write", "lms.class.read");
    }

    @Test
    void theOlderAssetNamesStandForWhatTheirHoldersCouldAlreadyDoAndNoMore() {
        Set<String> staff = Set.of("ams.read", "ams.manage");
        assertThat(PermissionUmbrellas.holds(staff, "ams.movement.manage")).isTrue();
        assertThat(PermissionUmbrellas.holds(staff, "ams.cost.read")).isFalse();
        assertThat(PermissionUmbrellas.holds(staff, "ams.asset.delete")).isFalse();
        Set<String> manager = Set.of("ams.read", "ams.manage", "ams.delete", "ams.finance");
        assertThat(PermissionUmbrellas.holds(manager, "ams.cost.edit")).isTrue();
        assertThat(PermissionUmbrellas.holds(manager, "ams.depreciation.export")).isFalse();
        Set<String> admin = Set.of("ams.read", "ams.manage", "ams.delete", "ams.finance", "ams.admin");
        assertThat(PermissionUmbrellas.holds(admin, "ams.asset.export")).as("a right nobody had before").isFalse();
        assertThat(PermissionUmbrellas.without(manager, "ams.cost.read")).doesNotContain("ams.finance", "ams.cost.read")
                .contains("ams.cost.edit", "ams.depreciation.close", "ams.manage");
    }

    @Test
    void theWildcardHoldsEverything() {
        assertThat(PermissionUmbrellas.holds(Set.of("*"), "lms.grade.read")).isTrue();
        assertThat(PermissionUmbrellas.holds(Set.of("lms.manage"), "lms.grade.read")).isTrue();
        assertThat(PermissionUmbrellas.holds(Set.of("lms.manage"), "lms.student.read")).isFalse();
    }
}
