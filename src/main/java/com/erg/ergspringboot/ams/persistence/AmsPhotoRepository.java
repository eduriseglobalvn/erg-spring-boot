package com.erg.ergspringboot.ams.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsPhotoRepository extends JpaRepository<AmsPhoto, String> {

    List<AmsPhoto> findByTenantIdAndAssetIdOrderByCreatedAtAsc(String tenantId, String assetId);
}
