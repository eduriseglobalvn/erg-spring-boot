package com.erg.ergspringboot.users.internal.directory;

import com.erg.ergspringboot.users.UserPlacementDirectory;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;

/** JPA-backed implementation of the placement read port; delegates one-to-one to the repositories. */
@Service
public final class UserPlacementDirectoryAdapter implements UserPlacementDirectory {

    private final UserAccessScopeRepository scopes;
    private final UserRoleAssignmentRepository assignments;

    public UserPlacementDirectoryAdapter(UserAccessScopeRepository scopes, UserRoleAssignmentRepository assignments) {
        this.scopes = scopes;
        this.assignments = assignments;
    }

    @Override
    public List<AccessScopeView> findAccessScopes(Collection<String> userIds) {
        return scopes.findByUserIdInOrderByCreatedAtAsc(userIds).stream()
                .map(scope -> new AccessScopeView(scope.getUserId(), scope.getEducationUnitId()))
                .toList();
    }

    @Override
    public List<RoleAssignmentView> findActiveRoleAssignments(
            String tenantId, Collection<String> userIds, OffsetDateTime now) {
        return assignments.findActiveForUsers(tenantId, userIds, now).stream()
                .map(assignment -> new RoleAssignmentView(
                        assignment.getUserId(), assignment.getScopeType(), assignment.getScopeId()))
                .toList();
    }
}
