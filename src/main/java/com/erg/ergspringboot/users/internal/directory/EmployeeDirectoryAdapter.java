package com.erg.ergspringboot.users.internal.directory;

import com.erg.ergspringboot.users.EmployeeDirectory;
import com.erg.ergspringboot.users.persistence.EmployeeProfile;
import com.erg.ergspringboot.users.persistence.EmployeeProfileRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** JPA-backed implementation of the employee read port; delegates one-to-one to the repository. */
@Service
public final class EmployeeDirectoryAdapter implements EmployeeDirectory {

    private final EmployeeProfileRepository profiles;

    public EmployeeDirectoryAdapter(EmployeeProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Override
    public Optional<EmployeeProfileView> findByUserIdAndTenantId(String userId, String tenantId) {
        return profiles.findByUserIdAndTenantId(userId, tenantId).map(EmployeeDirectoryAdapter::view);
    }

    @Override
    public List<EmployeeProfileView> findByTenantIdAndUserIdIn(String tenantId, Collection<String> userIds) {
        return profiles.findByTenantIdAndUserIdIn(tenantId, userIds).stream().map(EmployeeDirectoryAdapter::view).toList();
    }

    private static EmployeeProfileView view(EmployeeProfile profile) {
        return new EmployeeProfileView(profile.getUserId(), profile.getEmployeeCode(), profile.getDepartmentId(),
                profile.getManagerId(), profile.getJoinedAt());
    }
}
