package com.erg.ergspringboot.organization.internal;

import com.erg.ergspringboot.common.response.organization.EducationUnitResponses.EducationUnitListResponse;
import com.erg.ergspringboot.common.response.organization.EducationUnitResponses.EducationUnitResponse;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.EducationUnitDirectory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Organization-owned read use case; the public facade returns DTOs only. */
@Service
public class OrganizationEducationUnitQuery {

    private final EducationUnitDirectory educationUnitRepository;

    public OrganizationEducationUnitQuery(EducationUnitDirectory educationUnitRepository) {
        this.educationUnitRepository = educationUnitRepository;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "organizationEducationUnits", key = "{#access.tenantId(), #access.scopeFingerprint()}")
    public EducationUnitListResponse list(UserAccessContext access) {
        var managedIds = access.managedEducationUnitIds();
        var limit = PageRequest.of(0, 500);
        var units = managedIds.contains("*")
                ? educationUnitRepository.findByTenantIdOrderByNameAsc(access.tenantId(), limit)
                : managedIds.isEmpty()
                        ? java.util.List.<EducationUnitView>of()
                        : educationUnitRepository.findByTenantIdAndIdInOrderByNameAsc(
                                access.tenantId(), managedIds, limit);
        return new EducationUnitListResponse(units.stream().map(this::toResponse).toList());
    }

    private EducationUnitResponse toResponse(EducationUnitView unit) {
        return new EducationUnitResponse(
                unit.id(), unit.name(), unit.slug(), unit.type(), unit.parentId(),
                unit.logoUrl(), unit.description(), unit.status());
    }
}
