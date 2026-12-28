package com.erg.ergspringboot.timekeeping.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TkShiftRepository extends JpaRepository<TkShift, String> {

    /** A null school: the company's shifts. */
    List<TkShift> findByTenantIdAndSchoolIdOrderByStartTimeAsc(String tenantId, String schoolId);

    List<TkShift> findByTenantIdAndSchoolIdAndActiveTrueOrderByStartTimeAsc(String tenantId, String schoolId);

    Optional<TkShift> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTenantIdAndSchoolId(String tenantId, String schoolId);

    List<TkShift> findByTenantId(String tenantId);

    /** Tenants that configured at least one shift (read under maintenance by the daily close). */
    @Query("select distinct s.tenantId from TkShift s order by s.tenantId")
    List<String> findTenantIds();
}
