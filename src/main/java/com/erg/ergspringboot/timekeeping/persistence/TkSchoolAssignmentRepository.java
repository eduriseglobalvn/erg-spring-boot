package com.erg.ergspringboot.timekeeping.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TkSchoolAssignmentRepository extends JpaRepository<TkSchoolAssignment, String> {

    Optional<TkSchoolAssignment> findByIdAndTenantId(String id, String tenantId);

    List<TkSchoolAssignment> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<TkSchoolAssignment> findByTenantIdAndUserIdAndSchoolId(String tenantId, String userId, String schoolId);

    List<TkSchoolAssignment> findByTenantIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(String tenantId,
            LocalDate startsOn, LocalDate endsOn);

    List<TkSchoolAssignment> findByTenantIdAndUserIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(String tenantId,
            String userId, LocalDate startsOn, LocalDate endsOn);

    /** Across tenants: for the reminder job, under the maintenance context. */
    @Query("select distinct a.tenantId from TkSchoolAssignment a"
            + " where a.stoppedAt is null and a.startsOn <= :date and a.endsOn >= :date")
    List<String> findTenantIdsRunningOn(@Param("date") LocalDate date);
}
