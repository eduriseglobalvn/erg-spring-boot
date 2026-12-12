package com.erg.ergspringboot.users;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Read port for employee-profile facts other modules need (reporting line, department, join date). */
public interface EmployeeDirectory {

    record EmployeeProfileView(
            String userId, String employeeCode, String departmentId, String managerId, LocalDate joinedAt) {}

    Optional<EmployeeProfileView> findByUserIdAndTenantId(String userId, String tenantId);

    List<EmployeeProfileView> findByTenantIdAndUserIdIn(String tenantId, Collection<String> userIds);
}
