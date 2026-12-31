package com.erg.ergspringboot.timekeeping.persistence;

import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TkSchoolAssignmentRepository extends JpaRepository<TkSchoolAssignment, String> {

    List<TkSchoolAssignment> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<TkSchoolAssignment> findByTenantIdAndUserIdAndSchoolId(String tenantId, String userId, String schoolId);

    List<TkSchoolAssignment> findByTenantIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(String tenantId,
            LocalDate startsOn, LocalDate endsOn);

    List<TkSchoolAssignment> findByTenantIdAndUserIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(String tenantId,
            String userId, LocalDate startsOn, LocalDate endsOn);

    /** Held until the transaction ends, so an edit and a stop of one row never write over each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from TkSchoolAssignment a where a.id = :id and a.tenantId = :tenantId")
    Optional<TkSchoolAssignment> lockByIdAndTenantId(@Param("id") String id, @Param("tenantId") String tenantId);

    /** The id alone: reading the row here would leave a stale copy in the persistence context. */
    @Query("select a.continuesId from TkSchoolAssignment a where a.id = :id and a.tenantId = :tenantId")
    Optional<String> findContinuedId(@Param("id") String id, @Param("tenantId") String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<TkSchoolAssignment> findByTenantIdAndContinuesId(String tenantId, String continuesId);

    /** Across tenants: for the reminder job, under the maintenance context. */
    @Query("select distinct a.tenantId from TkSchoolAssignment a"
            + " where a.stoppedAt is null and a.startsOn <= :date and a.endsOn >= :date")
    List<String> findTenantIdsRunningOn(@Param("date") LocalDate date);
}
