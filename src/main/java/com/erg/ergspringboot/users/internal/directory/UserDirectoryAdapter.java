package com.erg.ergspringboot.users.internal.directory;

import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/**
 * JPA-backed implementation of the user directory port.  This is the only
 * calendar-directory adapter that may know
 * about {@code model.users.User} or {@code UserRepository}.
 */
@Service
public final class UserDirectoryAdapter implements UserDirectoryPort {

    private final UserRepository users;

    public UserDirectoryAdapter(UserRepository users) {
        this.users = users;
    }

    @Override
    public List<UserAccountProjection> findCalendarTeachersByTenant(String tenantId, Pageable pageable) {
        return map(users.findCalendarTeachersByTenant(tenantId, pageable), tenantId);
    }

    @Override
    public List<UserAccountProjection> findCalendarTeachersByTenant(String tenantId) {
        return map(users.findCalendarTeachersByTenant(tenantId), tenantId);
    }

    @Override
    public List<UserAccountProjection> findCalendarTeachersByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds, Pageable pageable) {
        return map(users.findCalendarTeachersByTenantAndSchoolIds(tenantId, schoolIds, pageable), tenantId);
    }

    @Override
    public List<UserAccountProjection> findCalendarTeachersByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds) {
        return map(users.findCalendarTeachersByTenantAndSchoolIds(tenantId, schoolIds), tenantId);
    }

    @Override
    public List<UserAccountProjection> findByTenantIdAndIds(String tenantId, Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return map(users.findByTenantIdAndIdInAnyStatus(tenantId, ids), tenantId);
    }

    @Override
    public List<String> findActiveStaffUserIds(String tenantId, Pageable pageable) {
        return users.findActiveStaffUserIds(tenantId, pageable);
    }

    @Override
    public List<UserAccountProjection> findAllById(Collection<String> ids) {
        return users.findAllById(ids).stream().map(value -> map(value, value.getTenantId())).toList();
    }

    @Override
    public List<UserAccountProjection> findActiveByTenantIdAndIds(String tenantId, Collection<String> ids) {
        return map(users.findByTenantIdAndIdIn(tenantId, ids), tenantId);
    }

    @Override
    public List<String> findActiveUserIdsHoldingPermission(String tenantId, String permission, LocalDate date) {
        return users.findActiveUserIdsHoldingPermission(tenantId, permission, date);
    }

    @Override
    public List<String> findActiveUserIdsHoldingRole(String tenantId, String roleName) {
        return users.findActiveUserIdsHoldingRole(tenantId, roleName);
    }

    private List<UserAccountProjection> map(List<User> values, String tenantId) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .filter(value -> value != null)
                .map(value -> map(value, tenantId))
                .toList();
    }

    private UserAccountProjection map(User value, String tenantId) {
        return new UserAccountProjection(
                value.getId(), tenantId, value.getFullName(), value.getEmail(), value.getStatus());
    }
}
