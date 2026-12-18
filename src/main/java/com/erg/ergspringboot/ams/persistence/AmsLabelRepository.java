package com.erg.ergspringboot.ams.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AmsLabelRepository extends JpaRepository<AmsLabel, String> {

    Optional<AmsLabel> findByTokenAndTenantId(String token, String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from AmsLabel l where l.token = :token and l.tenantId = :tenantId")
    Optional<AmsLabel> lockByTokenAndTenantId(@Param("token") String token, @Param("tenantId") String tenantId);

    long countByTenantIdAndBatchCode(String tenantId, String batchCode);
}
