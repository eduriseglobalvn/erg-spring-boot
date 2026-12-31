package com.erg.ergspringboot.authorization.catalog;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog.JobRole;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ActionDef;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ResourceDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the access console reads: the switch catalog and each role as a set of switches. Built from the catalogs
 * in this package only, so the frontend holds no role name, label or permission list of its own.
 */
public final class AccessCatalogViews {

    public record ActionView(String code, String label, List<String> permissions) {
    }

    public record ResourceView(String code, String label, List<ActionView> actions) {
    }

    public record ProductView(String code, String label, List<ResourceView> resources) {
    }

    public record ScopeTypeView(String code, String label) {
    }

    public record CatalogView(List<ProductView> products, List<ScopeTypeView> scopeTypes) {
    }

    /** {@code kind}: LOCKED (nobody edits it) or BUILT_IN. {@code status}: ACTIVE or PROPOSED (not assignable yet). */
    public record RoleSummary(String id, String code, String label, String position, String description, String kind,
                              String status, List<String> scopeTypes, boolean exclusive, int enabledActions,
                              int totalActions) {
    }

    public record RoleActionView(String code, String label, boolean enabled) {
    }

    public record RoleResourceView(String code, String label, List<RoleActionView> actions) {
    }

    public record RoleProductView(String code, String label, int enabledActions, int totalActions,
                                  List<RoleResourceView> resources) {
    }

    /** {@code otherPermissions}: what the role holds beyond the switches (umbrella names), listed for transparency. */
    public record RoleDetail(RoleSummary role, List<String> canDo, List<String> cannotDo,
                             List<RoleProductView> products, List<String> otherPermissions) {
    }

    private static final List<ScopeTypeView> SCOPE_TYPES = List.of(
            new ScopeTypeView("TENANT", "Toàn tổ chức"),
            new ScopeTypeView("CENTER", "Trung tâm"),
            new ScopeTypeView("SCHOOL", "Trường"),
            new ScopeTypeView("CLASS", "Lớp"));

    private AccessCatalogViews() {
    }

    public static CatalogView catalog() {
        List<ProductView> products = new ArrayList<>();
        for (Product product : Product.values()) {
            List<ResourceView> resources = ResourceCatalog.of(product).stream()
                    .map(resource -> new ResourceView(resource.code(), resource.label(), resource.actions().stream()
                            .map(action -> new ActionView(action.code(), action.label(), action.permissions()))
                            .toList()))
                    .toList();
            products.add(new ProductView(product.name(), product.label(), resources));
        }
        return new CatalogView(List.copyOf(products), SCOPE_TYPES);
    }

    public static List<RoleSummary> roles() {
        return JobRoleCatalog.all().stream().map(AccessCatalogViews::summary).toList();
    }

    public static Optional<RoleDetail> role(String roleId) {
        return JobRoleCatalog.find(roleId).map(AccessCatalogViews::detail);
    }

    /** A switch is on when the role holds every permission behind it; {@code *} turns every switch on. */
    static boolean enabled(Set<String> permissions, ActionDef action) {
        return permissions.contains("*") || permissions.containsAll(action.permissions());
    }

    private static RoleSummary summary(JobRole job) {
        BusinessRole role = job.role();
        int enabled = 0;
        int total = 0;
        for (ResourceDef resource : ResourceCatalog.all()) {
            for (ActionDef action : resource.actions()) {
                total++;
                if (enabled(role.permissions(), action)) {
                    enabled++;
                }
            }
        }
        String kind = role.permissions().contains("*") ? "LOCKED" : "BUILT_IN";
        return new RoleSummary(role.id(), role.code(), role.label(), job.position(), role.description(), kind,
                job.status().name(), job.scopeTypes(), role.exclusive(), enabled, total);
    }

    private static RoleDetail detail(JobRole job) {
        BusinessRole role = job.role();
        List<RoleProductView> products = new ArrayList<>();
        for (Product product : Product.values()) {
            int enabled = 0;
            int total = 0;
            List<RoleResourceView> resources = new ArrayList<>();
            for (ResourceDef resource : ResourceCatalog.of(product)) {
                List<RoleActionView> actions = new ArrayList<>();
                for (ActionDef action : resource.actions()) {
                    boolean on = enabled(role.permissions(), action);
                    total++;
                    if (on) {
                        enabled++;
                    }
                    actions.add(new RoleActionView(action.code(), action.label(), on));
                }
                resources.add(new RoleResourceView(resource.code(), resource.label(), List.copyOf(actions)));
            }
            products.add(new RoleProductView(product.name(), product.label(), enabled, total, List.copyOf(resources)));
        }
        Set<String> listed = ResourceCatalog.listedPermissions();
        List<String> other = new TreeSet<>(role.permissions()).stream().filter(name -> !listed.contains(name)).toList();
        return new RoleDetail(summary(job), role.canDo(), role.cannotDo(), List.copyOf(products), other);
    }
}
