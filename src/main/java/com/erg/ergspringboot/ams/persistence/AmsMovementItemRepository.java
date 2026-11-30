package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsMovementItemRepository extends JpaRepository<AmsMovementItem, String> {

    List<AmsMovementItem> findByTenantIdAndMovementId(String tenantId, String movementId);

    List<AmsMovementItem> findByTenantIdAndMovementIdIn(String tenantId, Collection<String> movementIds);

    /** Assets that already sit in a movement still under way (not signed, not cancelled). */
    @org.springframework.data.jpa.repository.Query("select i.assetId from AmsMovementItem i join AmsMovement m on m.id = i.movementId"
            + " where i.tenantId = :tenantId and i.assetId in :assetIds and m.status in ('draft', 'pending_approval', 'approved', 'installing')")
    List<String> findAssetIdsInOpenMovements(@org.springframework.data.repository.query.Param("tenantId") String tenantId,
            @org.springframework.data.repository.query.Param("assetIds") Collection<String> assetIds);
}
