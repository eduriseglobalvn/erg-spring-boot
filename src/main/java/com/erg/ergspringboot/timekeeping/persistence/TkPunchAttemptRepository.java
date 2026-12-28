package com.erg.ergspringboot.timekeeping.persistence;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TkPunchAttemptRepository extends JpaRepository<TkPunchAttempt, String> {

    boolean existsByTenantIdAndUserIdAndIdempotencyKey(String tenantId, String userId, String idempotencyKey);

    long countByTenantIdAndUserIdAndWorkDate(String tenantId, String userId, LocalDate workDate);

    List<TkPunchAttempt> findByTenantIdAndUserIdAndWorkDateOrderByTappedAtAsc(String tenantId, String userId, LocalDate workDate);
}
