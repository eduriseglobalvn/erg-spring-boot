package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsAccessoryRepository extends JpaRepository<AmsAccessory, String> {

    List<AmsAccessory> findByAssetIdOrderByKindAsc(String assetId);

    List<AmsAccessory> findByAssetIdInOrderByKindAsc(Collection<String> assetIds);
}
