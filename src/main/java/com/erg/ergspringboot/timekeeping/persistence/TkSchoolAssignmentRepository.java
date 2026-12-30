package com.erg.ergspringboot.timekeeping.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TkSchoolAssignmentRepository extends JpaRepository<TkSchoolAssignment, String> {

    Optional<TkSchoolAssignment> findByIdAndTenantId(String id, String tenantId);

    List<TkSchoolAssignment> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<TkSchoolAssignment> findByTenantIdAndUserIdAndSchoolId(String tenantId, String userId, String schoolId);
}
