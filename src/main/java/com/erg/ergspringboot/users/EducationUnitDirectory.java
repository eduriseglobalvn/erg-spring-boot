package com.erg.ergspringboot.users;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Read port for cross-module education-unit lookups. Callers get {@link EducationUnitView}
 * values and never the JPA entity or its repository. Writes stay inside the owning module.
 */
public interface EducationUnitDirectory {

    Optional<EducationUnitView> findById(String id);

    Optional<EducationUnitView> findByIdAndTenantId(String id, String tenantId);

    List<EducationUnitView> findAllById(Collection<String> ids);

    List<EducationUnitView> findByIdInOrderByNameAsc(Collection<String> ids);

    List<EducationUnitView> findByTenantIdOrderByNameAsc(String tenantId);

    List<EducationUnitView> findByTenantIdOrderByNameAsc(String tenantId, Pageable pageable);

    List<EducationUnitView> findByTenantIdAndIdInOrderByNameAsc(
            String tenantId, Collection<String> ids, Pageable pageable);

    Page<EducationUnitView> findPageByTenantIdOrderByNameAsc(String tenantId, Pageable pageable);

    Page<EducationUnitView> findPageByTenantIdAndIdInOrderByNameAsc(
            String tenantId, Collection<String> ids, Pageable pageable);
}
