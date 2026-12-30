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

    /** Held until the transaction ends, so an edit and a stop of one row never write over each other. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from TkSchoolAssignment a where a.id = :id and a.tenantId = :tenantId")
    Optional<TkSchoolAssignment> lockByIdAndTenantId(@Param("id") String id, @Param("tenantId") String tenantId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<TkSchoolAssignment> findByTenantIdAndContinuesId(String tenantId, String continuesId);

    /** Across tenants: for the reminder job, under the maintenance context. */
    @Query("select distinct a.tenantId from TkSchoolAssignment a"
            + " where a.stoppedAt is null and a.startsOn <= :date and a.endsOn >= :date")
    List<String> findTenantIdsRunningOn(@Param("date") LocalDate date);
}
