package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.PermissionCatalog.PermissionDef;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ActionDef;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ResourceDef;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class ResourceCatalogTest {

    @Test
    void everyPermissionIsBehindOneSwitchOrDeliberatelyHidden() {
        Set<String> catalog = new TreeSet<>();
        for (PermissionDef def : PermissionCatalog.all()) {
            catalog.add(def.name());
        }
        Set<String> placed = new TreeSet<>(ResourceCatalog.listedPermissions());
        placed.addAll(ResourceCatalog.hidden());

        // A new permission must be given a switch (or a reason to stay hidden) before it ships.
        assertThat(placed).isEqualTo(catalog);
        assertThat(ResourceCatalog.listedPermissions()).doesNotContainAnyElementsOf(ResourceCatalog.hidden());
    }

    @Test
    void noPermissionSitsBehindTwoSwitches() {
        List<String> names = new ArrayList<>();
        for (ResourceDef resource : ResourceCatalog.all()) {
            for (ActionDef action : resource.actions()) {
                names.addAll(action.permissions());
            }
        }
        assertThat(names).doesNotHaveDuplicates();
    }

    @Test
    void codesAreUniqueAndCarryTheirProduct() {
        Set<String> resourceCodes = new HashSet<>();
        for (ResourceDef resource : ResourceCatalog.all()) {
            assertThat(resourceCodes.add(resource.code())).as("resource code %s", resource.code()).isTrue();
            assertThat(resource.code()).startsWith(resource.product().name().toLowerCase(Locale.ROOT) + ".");
            assertThat(resource.label()).isNotBlank();
            assertThat(resource.actions()).isNotEmpty();
            Set<String> actionCodes = new HashSet<>();
            for (ActionDef action : resource.actions()) {
                assertThat(actionCodes.add(action.code())).as("%s.%s", resource.code(), action.code()).isTrue();
                assertThat(action.code()).matches("[a-z_]+");
                assertThat(action.label()).isNotBlank();
                assertThat(action.permissions()).isNotEmpty();
            }
        }
    }

    @Test
    void everyProductHasSwitches() {
        for (Product product : Product.values()) {
            assertThat(ResourceCatalog.of(product)).as(product.name()).isNotEmpty();
        }
    }
}
