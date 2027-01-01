package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.persistence.IamGroupGrant;
import com.erg.ergspringboot.authorization.persistence.IamGroupGrantRepository;
import com.erg.ergspringboot.authorization.persistence.IamGroupMember;
import com.erg.ergspringboot.authorization.persistence.IamGroupMemberRepository;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Component;

/** The two things the grant and the group services both do with a group. */
@Component
class AccessGroups {

    private final IamGroupMemberRepository members;
    private final IamGroupGrantRepository grants;
    private final UserRepository users;

    AccessGroups(IamGroupMemberRepository members, IamGroupGrantRepository grants, UserRepository users) {
        this.members = members;
        this.grants = grants;
        this.users = users;
    }

    List<User> people(String tenantId, String groupId) {
        List<String> ids = members.findByTenantIdAndGroupId(tenantId, groupId).stream().map(IamGroupMember::getUserId).toList();
        return ids.isEmpty() ? List.of() : users.findWithAuthorityByTenantIdAndIdIn(tenantId, ids).stream()
                .filter(user -> !"DELETED".equalsIgnoreCase(user.getStatus())).toList();
    }

    void revoke(AccessCaller caller, IamGroupGrant grant, String reason) {
        grant.setRevokedAt(OffsetDateTime.now());
        grant.setRevokedBy(caller.userId());
        grant.setRevokeReason(reason);
        grants.saveAndFlush(grant);
    }
}
