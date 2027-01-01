package com.erg.ergspringboot.authorization.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamGroupMemberRepository extends JpaRepository<IamGroupMember, String> {

    List<IamGroupMember> findByTenantIdAndGroupId(String tenantId, String groupId);

    List<IamGroupMember> findByTenantIdAndUserIdIn(String tenantId, Collection<String> userIds);

    Optional<IamGroupMember> findByTenantIdAndGroupIdAndUserId(String tenantId, String groupId, String userId);
}
