package com.erg.ergspringboot.users;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;

/**
 * Small read port for cross-module account directory queries.
 *
 * <p>The port is intentionally expressed only in scalar values and immutable
 * projections.  Implementations may use the current JPA model, but callers
 * must not depend on that persistence detail.</p>
 */
public interface UserDirectoryPort {

    List<UserAccountProjection> findCalendarTeachersByTenant(String tenantId, Pageable pageable);

    List<UserAccountProjection> findCalendarTeachersByTenant(String tenantId);

    List<UserAccountProjection> findCalendarTeachersByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds, Pageable pageable);

    List<UserAccountProjection> findCalendarTeachersByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds);

    /** Accounts of the tenant among {@code ids}, whatever their status. */
    List<UserAccountProjection> findByTenantIdAndIds(String tenantId, Collection<String> ids);

    /** Accounts among {@code ids} in any tenant and status; each view carries the account's own tenant. */
    List<UserAccountProjection> findAllById(Collection<String> ids);

    /** Accounts of the tenant among {@code ids} whose status is ACTIVE. */
    List<UserAccountProjection> findActiveByTenantIdAndIds(String tenantId, Collection<String> ids);

    /** Ids of active users holding the permission on {@code date} (employment dates respected). */
    List<String> findActiveUserIdsHoldingPermission(String tenantId, String permission, LocalDate date);

    /** Active employees (employee profile, not terminated) by name; used to address staff. */
    List<String> findActiveStaffUserIds(String tenantId, Pageable pageable);

    /** Ids of active users in the tenant who hold the named role, directly or through an unexpired assignment. */
    List<String> findActiveUserIdsHoldingRole(String tenantId, String roleName);
}
