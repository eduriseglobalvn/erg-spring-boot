package com.erg.ergspringboot.platform.security;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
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

    /**
     * A role of the access console given for «Toàn tổ chức» reaches every school. Scopes are one set per account, not per
     * role, so this holds only while every role of the account that opens LMS data was given that way: a teacher who is
     * also an accountant must not become a teacher of every school.
     */
    public boolean coversWholeTenant(User user, Collection<UserRoleAssignment> grants) {
        if (user == null || grants.stream().noneMatch(EffectiveGrants::consoleTenantWide)) return false;
        if (user.getRoles() != null && user.getRoles().stream().anyMatch(role -> opensLms(role, user.getTenantId()))) return false;
        List<UserRoleAssignment> lms = grants.stream()
                .filter(grant -> grant.getRole() != null && opensLms(grant.getRole(), user.getTenantId())).toList();
        return !lms.isEmpty() && lms.stream().allMatch(EffectiveGrants::consoleTenantWide);
    }

    /**
     * True when everything that opens LMS data for this account came from the access console. Its schools then count with
     * their classes, because some LMS reads (assignments, hand-ins) ask for the class and not for its school. An account
     * with an older LMS role keeps the class list it always had.
     */
    public boolean onlyConsoleOpensLms(User user, Collection<UserRoleAssignment> grants) {
        if (user == null) return false;
        if (user.getRoles() != null && user.getRoles().stream().anyMatch(role -> opensLms(role, user.getTenantId()))) return false;
        List<UserRoleAssignment> lms = grants.stream()
                .filter(grant -> grant.getRole() != null && opensLms(grant.getRole(), user.getTenantId())).toList();
        return !lms.isEmpty() && lms.stream().allMatch(grant -> JobRoleCatalog.isConsoleOnly(grant.getRoleId()));
    }

    /**
     * The director looks at every school of the tenant, as the session bootstrap has always told the portals. Only while
     * nothing else opens LMS data for the account: scopes are one set per account, and a director who also teaches must
     * not become a teacher of every school.
     */
    public boolean directorSeesWholeTenant(User user, Collection<UserRoleAssignment> grants) {
        if (user == null) return false;
        List<Role> legacy = user.getRoles() == null ? List.of() : user.getRoles().stream().toList();
        if (!legacy.stream().filter(role -> opensLms(role, user.getTenantId())).allMatch(EffectiveGrants::isDirector)) return false;
        List<UserRoleAssignment> lms = grants.stream()
                .filter(grant -> grant.getRole() != null && opensLms(grant.getRole(), user.getTenantId())).toList();
        return lms.stream().allMatch(grant -> directorTenantWide(grant) || consoleTenantWide(grant))
                && (legacy.stream().anyMatch(EffectiveGrants::isDirector) || lms.stream().anyMatch(EffectiveGrants::directorTenantWide));
    }

    private static boolean isDirector(Role role) {
        return "director".equalsIgnoreCase(role.getName());
    }

    private static boolean directorTenantWide(UserRoleAssignment grant) {
        return "TENANT".equals(grant.getScopeType()) && isDirector(grant.getRole());
    }

    private static boolean consoleTenantWide(UserRoleAssignment grant) {
        return "TENANT".equals(grant.getScopeType()) && JobRoleCatalog.isConsoleOnly(grant.getRoleId());
    }

    /** A console role on a centre reaches the units below it. */
    public static boolean reachesUnitsBelow(UserRoleAssignment grant) {
        return "CENTER".equals(grant.getScopeType()) && JobRoleCatalog.isConsoleOnly(grant.getRoleId());
    }

    private boolean opensLms(Role role, String tenantId) {
        return permissionsOf(role, tenantId).stream().anyMatch(name -> name.startsWith("lms.") || "*".equals(name));
    }

    /**
     * Units reached by a grant on a centre: the centre's schools come with it. Only for the roles of the access console;
     * an older role on a centre keeps the reach it always had.
     */
    public List<String> unitsBelowCenters(String tenantId, Collection<UserRoleAssignment> grants) {
        if (source == null) return List.of();
        List<String> centers = grants.stream()
                .filter(EffectiveGrants::reachesUnitsBelow)
                .map(UserRoleAssignment::getScopeId).filter(Objects::nonNull).distinct().toList();
        return centers.isEmpty() ? List.of() : source.unitsBelow(tenant(tenantId), centers);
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
