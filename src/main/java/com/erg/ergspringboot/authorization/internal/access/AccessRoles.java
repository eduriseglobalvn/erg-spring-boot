package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.authorization.persistence.IamRoleProfile;
import com.erg.ergspringboot.authorization.persistence.IamRoleProfileRepository;
import com.erg.ergspringboot.platform.security.AccessGrantSource;
import com.erg.ergspringboot.platform.security.RoleAdjustments;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.RoleRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Every role of one tenant: the job roles with the tenant's switches, then the roles the tenant made. */
@Component
class AccessRoles {

    static final String CUSTOM = "CUSTOM";
    static final String BUILT_IN = "BUILT_IN";

    private final IamRoleProfileRepository profiles;
    private final AccessGrantSource switches;
    private final RoleRepository roles;

    AccessRoles(IamRoleProfileRepository profiles, AccessGrantSource switches, RoleRepository roles) {
        this.profiles = profiles;
        this.switches = switches;
        this.roles = roles;
    }

    @Transactional(readOnly = true)
    public List<AccessRole> list(String tenantId) {
        Map<String, IamRoleProfile> byRole = profiles.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .collect(Collectors.toMap(IamRoleProfile::getRoleId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        RoleAdjustments adjustments = switches.adjustments(tenantId);
        List<AccessRole> result = new ArrayList<>();
        for (JobRoleCatalog.JobRole job : JobRoleCatalog.all()) {
            IamRoleProfile profile = byRole.get(job.role().id());
            result.add(AccessRole.builtIn(job, adjustments.apply(job.role().id(), job.role().permissions()),
                    profile == null ? 0 : profile.getVersion(), profile == null ? null : profile.getUpdatedAt()));
        }
        List<IamRoleProfile> custom = byRole.values().stream().filter(row -> CUSTOM.equals(row.getKind())).toList();
        if (custom.isEmpty()) return result;
        Map<String, Role> stored = roles.findWithPermissionsByIds(custom.stream().map(IamRoleProfile::getRoleId).toList())
                .stream().collect(Collectors.toMap(Role::getId, Function.identity()));
        for (IamRoleProfile profile : custom) {
            Role role = stored.get(profile.getRoleId());
            if (role != null) result.add(custom(profile, role));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Optional<AccessRole> find(String tenantId, String roleId) {
        return list(tenantId).stream().filter(role -> role.id().equals(roleId)).findFirst();
    }

    @Transactional(readOnly = true)
    public Map<String, AccessRole> byId(String tenantId) {
        return list(tenantId).stream().collect(Collectors.toMap(AccessRole::id, Function.identity(), (a, b) -> a,
                LinkedHashMap::new));
    }

    static List<String> scopeTypes(String stored) {
        return stored == null || stored.isBlank() ? List.of() : List.of(stored.split(","));
    }

    private static AccessRole custom(IamRoleProfile profile, Role role) {
        Set<String> permissions = new TreeSet<>();
        if (role.getPermissions() != null) role.getPermissions().stream().map(Permission::getName).forEach(permissions::add);
        return new AccessRole(role.getId(), role.getName(), profile.getLabel(), profile.getLabel(),
                profile.getDescription() == null ? "" : profile.getDescription(), List.of(), List.of(),
                AccessRole.Kind.CUSTOM, scopeTypes(profile.getScopeTypes()), false, profile.getBasedOn(),
                permissions, permissions, profile.getVersion(), profile.getUpdatedAt());
    }
}
