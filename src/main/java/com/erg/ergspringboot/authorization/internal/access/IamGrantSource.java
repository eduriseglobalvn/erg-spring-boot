package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.persistence.IamGroupGrant;
import com.erg.ergspringboot.authorization.persistence.IamGroupGrantRepository;
import com.erg.ergspringboot.authorization.persistence.IamGroupMember;
import com.erg.ergspringboot.authorization.persistence.IamGroupMemberRepository;
import com.erg.ergspringboot.authorization.persistence.IamRoleAdjustment;
import com.erg.ergspringboot.authorization.persistence.IamRoleAdjustmentRepository;
import com.erg.ergspringboot.platform.security.AccessGrantSource;
import com.erg.ergspringboot.platform.security.RoleAdjustments;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.RoleRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Group grants and built-in role switches, read from the IAM tables each time an account's access is computed. Not
 * cached here on purpose: the principal built from them is ({@code PrincipalCache}, evicted on every write to these
 * tables), and a second cache could feed a rebuilt principal the switches from before the write.
 */
@Component
public class IamGrantSource implements AccessGrantSource {

    private final IamGroupMemberRepository members;
    private final IamGroupGrantRepository grants;
    private final IamRoleAdjustmentRepository adjustments;
    private final RoleRepository roles;
    private final AccessScopes units;

    public IamGrantSource(IamGroupMemberRepository members, IamGroupGrantRepository grants,
            IamRoleAdjustmentRepository adjustments, RoleRepository roles, AccessScopes units) {
        this.members = members;
        this.grants = grants;
        this.adjustments = adjustments;
        this.roles = roles;
        this.units = units;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserRoleAssignment> groupGrants(String tenantId, Collection<String> userIds, OffsetDateTime now) {
        if (userIds == null || userIds.isEmpty()) return List.of();
        Map<String, List<String>> usersByGroup = members.findByTenantIdAndUserIdIn(tenantId, userIds).stream()
                .collect(Collectors.groupingBy(IamGroupMember::getGroupId,
                        Collectors.mapping(IamGroupMember::getUserId, Collectors.toList())));
        if (usersByGroup.isEmpty()) return List.of();
        List<IamGroupGrant> active = grants.findActive(tenantId, usersByGroup.keySet(), now);
        if (active.isEmpty()) return List.of();
        Map<String, Role> rolesById = roles.findWithPermissionsByIds(
                        active.stream().map(IamGroupGrant::getRoleId).distinct().toList()).stream()
                .collect(Collectors.toMap(Role::getId, Function.identity()));
        List<UserRoleAssignment> result = new ArrayList<>();
        for (IamGroupGrant grant : active) {
            Role role = rolesById.get(grant.getRoleId());
            if (role == null) continue;
            for (String userId : usersByGroup.get(grant.getGroupId())) {
                result.add(assignment(grant, role, userId));
            }
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public RoleAdjustments adjustments(String tenantId) {
        List<IamRoleAdjustment> rows = adjustments.findByTenantId(tenantId);
        if (rows.isEmpty()) return RoleAdjustments.NONE;
        RoleAdjustments.Builder builder = RoleAdjustments.builder();
        for (IamRoleAdjustment row : rows) {
            if ("GRANT".equals(row.getEffect())) builder.grant(row.getRoleId(), row.getPermission());
            else builder.revoke(row.getRoleId(), row.getPermission());
        }
        return builder.build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> unitsBelow(String tenantId, Collection<String> unitIds) {
        return unitIds.isEmpty() ? List.of() : units.below(tenantId, unitIds);
    }

    private static UserRoleAssignment assignment(IamGroupGrant grant, Role role, String userId) {
        UserRoleAssignment row = new UserRoleAssignment();
        row.setId(grant.getId());
        row.setUserId(userId);
        row.setRoleId(role.getId());
        row.setRole(role);
        row.setTenantId(grant.getTenantId());
        row.setScopeType(grant.getScopeType());
        row.setScopeId(grant.getScopeId());
        row.setExpiresAt(grant.getExpiresAt());
        row.setAssignedBy(grant.getGrantedBy());
        row.setCreatedAt(grant.getCreatedAt());
        return row;
    }
}
