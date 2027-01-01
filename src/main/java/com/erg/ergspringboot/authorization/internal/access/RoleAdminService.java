package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleDetail;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleSummary;
import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Screen;
import com.erg.ergspringboot.authorization.internal.access.AccessException.Code;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.RolePreview;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.SwitchChange;
import com.erg.ergspringboot.authorization.persistence.IamRoleAdjustment;
import com.erg.ergspringboot.authorization.persistence.IamRoleAdjustmentRepository;
import com.erg.ergspringboot.authorization.persistence.IamRoleProfile;
import com.erg.ergspringboot.authorization.persistence.IamRoleProfileRepository;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.authorization.PermissionRepository;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.RoleRepository;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roles of one tenant as sets of switches: read, make, change, restore, delete, and what a change would do. */
@Service
public class RoleAdminService {

    /** {@code null} fields stay as they are on an update. */
    public record RoleDraft(String label, String description, String basedOn, List<String> scopeTypes, List<String> actions) {
    }

    private final AccessRoles accessRoles;
    private final AccessReadStore store;
    private final AccessWriteLog log;
    private final IamRoleProfileRepository profiles;
    private final IamRoleAdjustmentRepository adjustments;
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final AccessRules rules;

    RoleAdminService(AccessRoles accessRoles, AccessReadStore store, AccessWriteLog log, IamRoleProfileRepository profiles,
            IamRoleAdjustmentRepository adjustments, RoleRepository roles, PermissionRepository permissions,
            AccessRules rules) {
        this.accessRoles = accessRoles;
        this.store = store;
        this.log = log;
        this.profiles = profiles;
        this.adjustments = adjustments;
        this.roles = roles;
        this.permissions = permissions;
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public List<RoleSummary> list(String tenantId, String kind, String query) {
        Map<String, Integer> holders = store.holders(tenantId);
        String wanted = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase(Locale.ROOT);
        String text = query == null ? "" : plain(query);
        return accessRoles.list(tenantId).stream()
                .filter(role -> wanted == null || role.kind().name().equals(wanted))
                .filter(role -> plain(role.label() + " " + role.shortLabel()).contains(text))
                .map(role -> AccessCatalogViews.summary(role, holders.getOrDefault(role.id(), 0))).toList();
    }

    @Transactional(readOnly = true)
    public RoleDetail get(String tenantId, String roleId) {
        return detail(tenantId, require(tenantId, roleId));
    }

    @Transactional
    public RoleDetail create(AccessCaller caller, RoleDraft draft) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        Set<String> actions = knownActions(draft.actions());
        List<String> scopeTypes = knownScopeTypes(draft.scopeTypes());
        String basedOn = draft.basedOn() == null || draft.basedOn().isBlank() ? null
                : require(tenantId, draft.basedOn()).id();
        requireFreeLabel(tenantId, draft.label().trim(), null);
        Set<String> names = AccessRole.withSwitches(Set.of(), actions);
        requireWholeTenant(caller);
        caller.requireCovers(names);

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 28);
        Role role = new Role();
        role.setId(JobRoleCatalog.CUSTOM_ROLE_PREFIX + suffix);
        role.setName("custom." + tenantId.toLowerCase(Locale.ROOT) + "." + slug(draft.label()) + "-" + suffix.substring(0, 6));
        role.setIsDefault(false);
        role.setUpdatedBy(caller.userId());
        role.setPermissions(new LinkedHashSet<>(rows(names)));
        roles.saveAndFlush(role);
        IamRoleProfile profile = new IamRoleProfile();
        profile.setTenantId(tenantId);
        profile.setRoleId(role.getId());
        profile.setKind(AccessRoles.CUSTOM);
        profile.setLabel(draft.label().trim());
        profile.setDescription(blankToNull(draft.description()));
        profile.setScopeTypes(String.join(",", scopeTypes));
        profile.setBasedOn(basedOn);
        profile.setVersion(1);
        profile.setCreatedBy(caller.userId());
        profile.setUpdatedBy(caller.userId());
        profiles.saveAndFlush(profile);

        AccessRole after = require(tenantId, role.getId());
        record(caller, "ACCESS_ROLE_CREATED", null, after, List.of());
        return detail(tenantId, after);
    }

    @Transactional
    public RoleDetail update(AccessCaller caller, String roleId, RoleDraft draft, long version) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        AccessRole before = requireEditable(tenantId, roleId);
        if (before.version() != version) throw new AccessException(Code.ROLE_VERSION_CONFLICT);
        Set<String> names = AccessRole.withSwitches(before.permissions(), knownActions(draft.actions()));
        requireMayChange(caller, before, names);
        if (before.kind() == AccessRole.Kind.BUILT_IN) {
            storeSwitches(caller, before, names);
        } else {
            storeCustom(caller, before, draft, names);
        }
        return finish(caller, "ACCESS_ROLE_UPDATED", before);
    }

    @Transactional
    public RoleDetail restoreDefault(AccessCaller caller, String roleId) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        AccessRole before = requireEditable(tenantId, roleId);
        if (before.kind() != AccessRole.Kind.BUILT_IN) throw new AccessException(Code.ROLE_NOT_BUILT_IN);
        requireMayChange(caller, before, before.defaults());
        storeSwitches(caller, before, before.defaults());
        return finish(caller, "ACCESS_ROLE_RESTORED", before);
    }

    @Transactional
    public void delete(AccessCaller caller, String roleId) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        AccessRole before = requireEditable(tenantId, roleId);
        if (before.kind() != AccessRole.Kind.CUSTOM) throw new AccessException(Code.ROLE_NOT_CUSTOM);
        if (store.countGrants(tenantId, new AccessReadStore.GrantFilter(null, null, null, roleId, "ACTIVE", null)) > 0) {
            throw new AccessException(Code.ROLE_IN_USE);
        }
        requireMayChange(caller, before, Set.of());
        profiles.findByTenantIdAndRoleId(tenantId, roleId).ifPresent(profiles::delete);
        profiles.flush();
        roles.deleteById(roleId);
        roles.flush();
        record(caller, "ACCESS_ROLE_DELETED", before, null, List.of());
    }

    @Transactional(readOnly = true)
    public RolePreview preview(String tenantId, String roleId, List<String> actions) {
        AccessRole before = require(tenantId, roleId);
        Set<String> names = before.kind() == AccessRole.Kind.LOCKED ? before.permissions()
                : AccessRole.withSwitches(before.permissions(), knownActions(actions));
        Set<String> now = before.actions();
        Set<String> then = AccessRole.switchesOn(names);
        List<String> screensNow = screens(before.permissions());
        List<String> screensThen = screens(names);
        return new RolePreview(changes(then, now), changes(now, then), store.holderIds(tenantId, roleId).size(),
                screensThen.stream().filter(label -> !screensNow.contains(label)).toList(),
                screensNow.stream().filter(label -> !screensThen.contains(label)).toList());
    }

    private RoleDetail finish(AccessCaller caller, String action, AccessRole before) {
        AccessRole after = require(caller.tenantId(), before.id());
        List<String> reached = after.permissions().equals(before.permissions()) ? List.of()
                : store.holderIds(caller.tenantId(), before.id());
        record(caller, action, before, after, reached);
        return detail(caller.tenantId(), after);
    }

    /** Only names that differ from the job role's own set are stored, so a later catalog change still reaches the role. */
    private void storeSwitches(AccessCaller caller, AccessRole role, Set<String> names) {
        Map<String, String> wanted = new LinkedHashMap<>();
        names.stream().filter(name -> !role.defaults().contains(name)).forEach(name -> wanted.put(name, "GRANT"));
        role.defaults().stream().filter(name -> !names.contains(name)).forEach(name -> wanted.put(name, "REVOKE"));
        Map<String, IamRoleAdjustment> stored = adjustments.findByTenantIdAndRoleId(caller.tenantId(), role.id()).stream()
                .collect(Collectors.toMap(IamRoleAdjustment::getPermission, Function.identity()));
        for (IamRoleAdjustment row : stored.values()) {
            if (!wanted.containsKey(row.getPermission())) adjustments.delete(row);
        }
        wanted.forEach((permission, effect) -> {
            IamRoleAdjustment row = stored.get(permission);
            if (row != null && row.getEffect().equals(effect)) return;
            if (row == null) {
                row = new IamRoleAdjustment();
                row.setTenantId(caller.tenantId());
                row.setRoleId(role.id());
                row.setPermission(permission);
            }
            row.setEffect(effect);
            row.setUpdatedBy(caller.userId());
            adjustments.save(row);
        });
        adjustments.flush();
        IamRoleProfile profile = profiles.findByTenantIdAndRoleId(caller.tenantId(), role.id()).orElseGet(() -> {
            IamRoleProfile created = new IamRoleProfile();
            created.setTenantId(caller.tenantId());
            created.setRoleId(role.id());
            created.setKind(AccessRoles.BUILT_IN);
            created.setCreatedBy(caller.userId());
            return created;
        });
        bump(caller, role, profile);
    }

    private void storeCustom(AccessCaller caller, AccessRole before, RoleDraft draft, Set<String> names) {
        IamRoleProfile profile = profiles.findByTenantIdAndRoleId(caller.tenantId(), before.id())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vai trò"));
        if (draft.label() != null && !draft.label().isBlank()) {
            requireFreeLabel(caller.tenantId(), draft.label().trim(), before.id());
            profile.setLabel(draft.label().trim());
        }
        if (draft.description() != null) profile.setDescription(blankToNull(draft.description()));
        if (draft.scopeTypes() != null) profile.setScopeTypes(String.join(",", knownScopeTypes(draft.scopeTypes())));
        if (!names.equals(before.permissions())) {
            Role role = roles.findById(before.id()).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vai trò"));
            role.setPermissions(new LinkedHashSet<>(rows(names)));
            role.setUpdatedBy(caller.userId());
            roles.saveAndFlush(role);
        }
        bump(caller, before, profile);
    }

    private void bump(AccessCaller caller, AccessRole before, IamRoleProfile profile) {
        profile.setVersion(before.version() + 1);
        profile.setUpdatedBy(caller.userId());
        profiles.saveAndFlush(profile);
    }

    private void record(AccessCaller caller, String action, AccessRole before, AccessRole after, List<String> reached) {
        AccessRole subject = after == null ? before : after;
        Set<String> was = before == null ? Set.of() : before.actions();
        Set<String> is = after == null ? Set.of() : after.actions();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("roleId", subject.id());
        details.put("roleLabel", subject.label());
        details.put("roleKind", subject.kind().name());
        details.put("switchesAdded", labels(is, was));
        details.put("switchesRemoved", labels(was, is));
        details.put("before", state(before));
        details.put("after", state(after));
        details.put("affectedUsers", reached.size());
        log.record(caller, action, "ACCESS_ROLE", subject.id(), details, reached, subject.id());
    }

    private static Map<String, Object> state(AccessRole role) {
        if (role == null) return Map.of();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("label", role.label());
        state.put("scopeTypes", role.scopeTypes());
        state.put("switches", List.copyOf(role.actions()));
        state.put("version", role.version());
        return state;
    }

    private RoleDetail detail(String tenantId, AccessRole role) {
        return AccessCatalogViews.detail(role, store.holderIds(tenantId, role.id()).size());
    }

    private AccessRole require(String tenantId, String roleId) {
        return accessRoles.find(tenantId, roleId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vai trò"));
    }

    private AccessRole requireEditable(String tenantId, String roleId) {
        AccessRole role = require(tenantId, roleId);
        if (role.kind() == AccessRole.Kind.LOCKED) throw new AccessException(Code.ROLE_LOCKED);
        return role;
    }

    /** A role is the same in every school, so someone whose own access stops at certain schools does not shape it. */
    private void requireWholeTenant(AccessCaller caller) {
        rules.requireScopeWithinCaller(caller, AccessScopes.TENANT, null);
    }

    /**
     * Changing a role changes what everyone who holds it may do, switching off as much as switching on: the caller
     * holds all the role gives now and all it would give. A role held by someone outside the company stays view only.
     */
    private void requireMayChange(AccessCaller caller, AccessRole before, Set<String> after) {
        requireWholeTenant(caller);
        Set<String> touched = new TreeSet<>(after);
        touched.addAll(before.permissions());
        caller.requireCovers(touched);
        if (before.viewOnly() && after.stream().anyMatch(AccessRole::writes)
                && store.heldByExternal(caller.tenantId(), before.id())) {
            throw new AccessException(Code.ROLE_HELD_BY_EXTERNAL);
        }
    }

    private void requireFreeLabel(String tenantId, String label, String ownId) {
        boolean taken = accessRoles.list(tenantId).stream().filter(role -> !role.id().equals(ownId))
                .anyMatch(role -> role.label().equalsIgnoreCase(label));
        if (taken) throw new AccessException(Code.ROLE_LABEL_TAKEN);
    }

    private List<Permission> rows(Set<String> names) {
        if (names.isEmpty()) return List.of();
        List<Permission> rows = permissions.findByNameInIgnoreCase(names);
        if (rows.size() != names.size()) throw new IllegalStateException("permission rows are missing from the database");
        return rows;
    }

    private static Set<String> knownActions(List<String> actions) {
        Set<String> wanted = new LinkedHashSet<>(actions == null ? List.of() : actions);
        if (!ResourceCatalog.actionsByRef().keySet().containsAll(wanted)) throw new AccessException(Code.UNKNOWN_ACTION);
        return wanted;
    }

    private static List<String> knownScopeTypes(List<String> types) {
        Set<String> wanted = (types == null ? List.<String>of() : types).stream()
                .map(type -> type == null ? "" : type.trim().toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
        if (wanted.isEmpty() || !AccessScopes.TYPES.containsAll(wanted)) throw new AccessException(Code.SCOPE_TYPE_INVALID);
        return AccessScopes.TYPES.stream().filter(wanted::contains).toList();
    }

    private static List<SwitchChange> changes(Set<String> in, Set<String> notIn) {
        return in.stream().filter(ref -> !notIn.contains(ref))
                .map(ref -> new SwitchChange(ref, ResourceCatalog.labelOf(ref))).toList();
    }

    private static List<String> labels(Collection<String> in, Set<String> notIn) {
        return in.stream().filter(ref -> !notIn.contains(ref)).map(ResourceCatalog::labelOf).toList();
    }

    private static List<String> screens(Set<String> names) {
        List<String> labels = new ArrayList<>();
        for (Screen screen : ScreenCatalog.openTo(names)) labels.add(screen.portal().label() + ": " + screen.label());
        return labels;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Lower case without Vietnamese marks, so «ke toan» finds «Kế toán». */
    static String plain(String text) {
        return Normalizer.normalize(text.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd');
    }

    private static String slug(String label) {
        String slug = plain(label).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return slug.isEmpty() ? "role" : slug.substring(0, Math.min(slug.length(), 40));
    }
}
