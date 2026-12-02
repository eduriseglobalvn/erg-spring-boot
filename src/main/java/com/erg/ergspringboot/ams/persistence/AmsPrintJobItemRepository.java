package com.erg.ergspringboot.ams.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AmsPrintJobItemRepository extends JpaRepository<AmsPrintJobItem, String> {

    List<AmsPrintJobItem> findByTenantIdAndAssetIdAndState(String tenantId, String assetId, String state);

    @Query("select i.jobId, i.state, count(i) from AmsPrintJobItem i where i.tenantId = :tenantId"
            + " group by i.jobId, i.state")
    List<Object[]> countByJobAndState(@Param("tenantId") String tenantId);
}
