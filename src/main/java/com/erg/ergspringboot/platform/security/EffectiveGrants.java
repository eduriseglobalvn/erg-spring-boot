package com.erg.ergspringboot.platform.security;

import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The one place that answers "which grants does this account hold now and what do they give": direct assignments, the
 * grants of its groups, and the tenant's switches of the built-in roles. Login, the request principal, the session
 * endpoints and the account guard all read it, so they cannot disagree.
 */
@Component
public class EffectiveGrants {

    private final UserRoleAssignmentRepository direct;
    private AccessGrantSource source;

    public EffectiveGrants(UserRoleAssignmentRepository direct) {
        this.direct = direct;
    }

    /** Absent in focused unit tests: then only direct grants and the plain role definitions count. */
    @Autowired(required = false)
    void setSource(AccessGrantSource source) {
        this.source = source;
    }

    public List<UserRoleAssignment> of(String userId, String tenantId, OffsetDateTime now) {
        if (direct == null || userId == null) return List.of();
        return merged(direct.findActiveForUser(userId, tenantId, now), tenantId, List.of(userId), now);
    }

    public List<UserRoleAssignment> ofUsers(String tenantId, Collection<String> userIds, OffsetDateTime now) {
        if (direct == null || userIds.isEmpty()) return List.of();
        return merged(direct.findActiveForUsers(tenantId, userIds, now), tenantId, userIds, now);
    }

    public EffectivePermissionResolver.Result resolve(User user, Collection<UserRoleAssignment> grants) {
        if (user == null) return new EffectivePermissionResolver.Result(List.of(), List.of());
        return EffectivePermissionResolver.resolve(user.getRoles(), grants, adjustments(user.getTenantId()));
    }

    /** What a role gives in this tenant, after the tenant's switches. */
    public Set<String> permissionsOf(Role role, String tenantId) {
        List<String> names = role.getPermissions() == null ? List.of()
                : role.getPermissions().stream().map(Permission::getName).filter(Objects::nonNull).toList();
        return adjustments(tenantId).apply(role.getId(), names);
    }

    public boolean isStudentOnly(User user, OffsetDateTime now) {
        List<UserRoleAssignment> grants = of(user.getId(), tenant(user.getTenantId()), now);
        return isStudentOnly(user, grants);
    }

    public boolean isStudentOnly(User user, Collection<UserRoleAssignment> grants) {
        return StudentAccountPolicy.isStudentOnly(user, grants, resolve(user, grants));
    }

    public RoleAdjustments adjustments(String tenantId) {
        return source == null ? RoleAdjustments.NONE : source.adjustments(tenant(tenantId));
    }

    private List<UserRoleAssignment> merged(List<UserRoleAssignment> own, String tenantId, Collection<String> userIds,
            OffsetDateTime now) {
        List<UserRoleAssignment> viaGroups = source == null ? List.of() : source.groupGrants(tenantId, userIds, now);
        if (viaGroups.isEmpty()) return own == null ? List.of() : own;
        List<UserRoleAssignment> all = new ArrayList<>(own);
        all.addAll(viaGroups);
        return List.copyOf(all);
    }

    private static String tenant(String value) {
        return value == null || value.isBlank() ? "erg" : value.trim();
    }
}
