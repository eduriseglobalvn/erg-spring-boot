package com.erg.ergspringboot.authorization.persistence;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IamGroupGrantRepository extends JpaRepository<IamGroupGrant, String> {

    /** Grants in force now for a set of groups, oldest first like {@code UserRoleAssignmentRepository.findActiveForUser}. */
    @Query("""
            select g from IamGroupGrant g
            where g.tenantId = :tenantId and g.groupId in :groupIds and g.revokedAt is null
              and (g.expiresAt is null or g.expiresAt > :now)
            order by g.createdAt asc
            """)
    List<IamGroupGrant> findActive(@Param("tenantId") String tenantId, @Param("groupIds") Collection<String> groupIds,
            @Param("now") OffsetDateTime now);

    Optional<IamGroupGrant> findByIdAndTenantId(String id, String tenantId);

    List<IamGroupGrant> findByTenantIdAndGroupIdAndRevokedAtIsNull(String tenantId, String groupId);
}
