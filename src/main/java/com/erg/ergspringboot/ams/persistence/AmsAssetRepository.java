package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AmsAssetRepository extends JpaRepository<AmsAsset, String>, JpaSpecificationExecutor<AmsAsset> {

    Optional<AmsAsset> findByIdAndTenantId(String id, String tenantId);

    Optional<AmsAsset> findByTenantIdAndQrToken(String tenantId, String qrToken);

    Optional<AmsAsset> findByTenantIdAndCode(String tenantId, String code);

    Optional<AmsAsset> findByTenantIdAndSerialIgnoreCase(String tenantId, String serial);

    /** Public QR page: no tenant is known, the token is the capability. Run under the maintenance tenant scope. */
    Optional<AmsAsset> findByQrToken(String qrToken);

    List<AmsAsset> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    List<AmsAsset> findByTenantIdAndRoomId(String tenantId, String roomId);

    List<AmsAsset> findByTenantIdAndCostIsNotNull(String tenantId);

    List<AmsAsset> findByTenantId(String tenantId);

    List<AmsAsset> findByTenantIdAndContractIdIsNotNull(String tenantId);

    long countByTenantId(String tenantId);

    long countByTenantIdAndStatus(String tenantId, String status);

    long countByTenantIdAndLotId(String tenantId, String lotId);

    @Query("select count(distinct a.schoolId) from AmsAsset a where a.tenantId = :tenantId"
            + " and a.schoolId is not null and a.status in ('deployed', 'in_repair')")
    long countOnboardedSchools(@Param("tenantId") String tenantId);

    List<AmsAsset> findByTenantIdAndSchoolIdIsNotNull(String tenantId);

    List<AmsAsset> findByTenantIdAndRoomIdIn(String tenantId, Collection<String> roomIds);

    List<AmsAsset> findByTenantIdAndSchoolIdAndStatusIn(String tenantId, String schoolId, Collection<String> statuses);

    long countByTenantIdAndContractId(String tenantId, String contractId);

    boolean existsByTenantIdAndRoomId(String tenantId, String roomId);

    @Query("select a.contractId, count(a) from AmsAsset a where a.tenantId = :tenantId and a.contractId is not null"
            + " group by a.contractId")
    List<Object[]> countByContract(@Param("tenantId") String tenantId);
}
