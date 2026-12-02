package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsLotLineRepository extends JpaRepository<AmsLotLine, String> {

    List<AmsLotLine> findByTenantIdAndLotIdInOrderByLotIdAscLineNoAsc(String tenantId, Collection<String> lotIds);
}
