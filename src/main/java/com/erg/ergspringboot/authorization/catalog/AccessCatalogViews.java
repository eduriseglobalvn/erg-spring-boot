package com.erg.ergspringboot.authorization.catalog;

import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ActionDef;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ResourceDef;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the access console reads: the switch catalog and each role as a set of switches. Built from the catalogs
 * in this package only, so the frontend holds no role name, label or permission list of its own.
 */
public final class AccessCatalogViews {

    public record ActionView(String code, String label, List<String> permissions, DataClass dataClass) {
    }

    public record ResourceView(String code, String label, List<ActionView> actions) {
    }

    public record ProductView(String code, String label, List<ResourceView> resources) {
    }

    public record ScopeTypeView(String code, String label) {
    }

    public record CatalogView(List<ProductView> products, List<ScopeTypeView> scopeTypes) {
    }

    /**
     * {@code label} and {@code position} are both the job title; {@code shortLabel} is the older screens' name for it.
     * {@code kind}: LOCKED, BUILT_IN or CUSTOM. {@code status} is always ACTIVE. {@code adjusted}: switches that differ
     * from the default. {@code externalAllowed}: view only, so it may go to someone outside the company.
     */
    public record RoleSummary(String id, String code, String label, String shortLabel, String position, String description, String kind,
                              String status, List<String> scopeTypes, boolean exclusive, int enabledActions,
                              int totalActions, int holders, int adjusted, long version, OffsetDateTime updatedAt,
                              boolean externalAllowed, String basedOn) {
    }

    public record RoleActionView(String code, String label, boolean enabled, boolean defaultEnabled, boolean locked,
                                 DataClass dataClass) {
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
                            .map(action -> new ActionView(action.code(), action.label(), action.permissions(),
                                    ResourceCatalog.dataClass(action)))
                            .toList()))
                    .toList();
            products.add(new ProductView(product.name(), product.label(), resources));
        }
        return new CatalogView(List.copyOf(products), SCOPE_TYPES);
    }

    public static RoleSummary summary(AccessRole role, int holders) {
        return new RoleSummary(role.id(), role.code(), role.label(), role.shortLabel(), role.label(),
                role.description(), role.kind().name(), "ACTIVE", role.scopeTypes(), role.exclusive(), role.actions().size(),
                ResourceCatalog.actionsByRef().size(), holders, role.adjusted(), role.version(), role.updatedAt(),
                role.viewOnly(), role.basedOn());
    }

    public static RoleDetail detail(AccessRole role, int holders) {
        boolean locked = role.kind() == AccessRole.Kind.LOCKED;
        List<RoleProductView> products = new ArrayList<>();
        for (Product product : Product.values()) {
            int enabled = 0;
            int total = 0;
            List<RoleResourceView> resources = new ArrayList<>();
            for (ResourceDef resource : ResourceCatalog.of(product)) {
                List<RoleActionView> actions = new ArrayList<>();
                for (ActionDef action : resource.actions()) {
                    boolean on = AccessRole.on(role.permissions(), action);
                    total++;
                    if (on) enabled++;
                    actions.add(new RoleActionView(action.code(), action.label(), on,
                            AccessRole.on(role.defaults(), action), locked, ResourceCatalog.dataClass(action)));
                }
                resources.add(new RoleResourceView(resource.code(), resource.label(), List.copyOf(actions)));
            }
            products.add(new RoleProductView(product.name(), product.label(), enabled, total, List.copyOf(resources)));
        }
        Set<String> listed = ResourceCatalog.listedPermissions();
        List<String> other = new TreeSet<>(role.permissions()).stream().filter(name -> !listed.contains(name)).toList();
        return new RoleDetail(summary(role, holders), role.canDo(), role.cannotDo(), List.copyOf(products), other);
    }
}
