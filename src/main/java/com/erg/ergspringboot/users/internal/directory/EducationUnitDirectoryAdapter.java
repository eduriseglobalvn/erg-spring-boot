package com.erg.ergspringboot.users.internal.directory;

import com.erg.ergspringboot.users.EducationUnitDirectory;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/** JPA-backed implementation of the education-unit read port; delegates one-to-one to the repository. */
@Service
public final class EducationUnitDirectoryAdapter implements EducationUnitDirectory {

    private final EducationUnitRepository units;

    public EducationUnitDirectoryAdapter(EducationUnitRepository units) {
        this.units = units;
    }

    @Override
    public Optional<EducationUnitView> findById(String id) {
        return units.findById(id).map(EducationUnitDirectoryAdapter::view);
    }

    @Override
    public Optional<EducationUnitView> findByIdAndTenantId(String id, String tenantId) {
        return units.findByIdAndTenantId(id, tenantId).map(EducationUnitDirectoryAdapter::view);
    }

    @Override
    public List<EducationUnitView> findAllById(Collection<String> ids) {
        return views(units.findAllById(ids));
    }

    @Override
    public List<EducationUnitView> findByIdInOrderByNameAsc(Collection<String> ids) {
        return views(units.findByIdInOrderByNameAsc(ids));
    }

    @Override
    public List<EducationUnitView> findByTenantIdOrderByNameAsc(String tenantId) {
        return views(units.findByTenantIdOrderByNameAsc(tenantId));
    }

    @Override
    public List<EducationUnitView> findByTenantIdOrderByNameAsc(String tenantId, Pageable pageable) {
        return views(units.findByTenantIdOrderByNameAsc(tenantId, pageable));
    }

    @Override
    public List<EducationUnitView> findByTenantIdAndIdInOrderByNameAsc(
            String tenantId, Collection<String> ids, Pageable pageable) {
        return views(units.findByTenantIdAndIdInOrderByNameAsc(tenantId, ids, pageable));
    }

    @Override
    public Page<EducationUnitView> findPageByTenantIdOrderByNameAsc(String tenantId, Pageable pageable) {
        return units.findPageByTenantIdOrderByNameAsc(tenantId, pageable).map(EducationUnitDirectoryAdapter::view);
    }

    @Override
    public Page<EducationUnitView> findPageByTenantIdAndIdInOrderByNameAsc(
            String tenantId, Collection<String> ids, Pageable pageable) {
        return units.findPageByTenantIdAndIdInOrderByNameAsc(tenantId, ids, pageable)
                .map(EducationUnitDirectoryAdapter::view);
    }

    private static List<EducationUnitView> views(List<EducationUnit> values) {
        return values == null ? List.of() : values.stream().map(EducationUnitDirectoryAdapter::view).toList();
    }

    private static EducationUnitView view(EducationUnit unit) {
        return new EducationUnitView(
                unit.getId(), unit.getTenantId(), unit.getName(), unit.getSlug(), unit.getType(),
                unit.getParentId(), unit.getLogoUrl(), unit.getDescription(), unit.getStatus());
    }
}
