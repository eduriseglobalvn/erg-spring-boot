package com.erg.ergspringboot.users;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

/**
 * Read port for where a user is placed: their access scopes (education units) and their active
 * scoped role assignments. Both lists keep the repository order (user, then creation time).
 */
public interface UserPlacementDirectory {

    record AccessScopeView(String userId, String educationUnitId) {}

    record RoleAssignmentView(String userId, String scopeType, String scopeId) {}

    /** Access scopes of the given users, oldest first. */
    List<AccessScopeView> findAccessScopes(Collection<String> userIds);

    /** Role assignments of the given users that are not revoked and not expired at {@code now}. */
    List<RoleAssignmentView> findActiveRoleAssignments(String tenantId, Collection<String> userIds, OffsetDateTime now);
}
