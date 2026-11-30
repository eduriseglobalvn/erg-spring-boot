package com.erg.ergspringboot.ams.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsAssetEventRepository extends JpaRepository<AmsAssetEvent, String> {

    List<AmsAssetEvent> findByTenantIdAndAssetIdOrderByAtDescCreatedAtDesc(String tenantId, String assetId);

    List<AmsAssetEvent> findTop5ByTenantIdOrderByAtDescCreatedAtDesc(String tenantId);
}
