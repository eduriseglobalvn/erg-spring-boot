package com.erg.ergspringboot.curriculum.internal.directory;

import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.LevelView;
import com.erg.ergspringboot.curriculum.persistence.CurriculumLevel;
import com.erg.ergspringboot.curriculum.persistence.CurriculumLevelRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/** JPA-backed implementation of the level read port; delegates one-to-one to the repository. */
@Component
class CurriculumLevelDirectoryAdapter implements CurriculumCatalogDirectory.Levels {

    private final CurriculumLevelRepository levels;

    CurriculumLevelDirectoryAdapter(CurriculumLevelRepository levels) {
        this.levels = levels;
    }

    @Override
    public List<LevelView> findAllById(Collection<String> ids) {
        return views(levels.findAllById(ids));
    }

    @Override
    public List<LevelView> findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
            String tenantId, Collection<String> subjectIds, String status) {
        return views(levels.findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                tenantId, subjectIds, status));
    }

    @Override
    public List<LevelView> findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
            String tenantId, Collection<String> subjectIds, String status, Pageable pageable) {
        return views(levels.findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                tenantId, subjectIds, status, pageable));
    }

    private static List<LevelView> views(List<CurriculumLevel> values) {
        return values == null ? null : values.stream()
                .map(level -> new LevelView(level.getId(), level.getTenantId(), level.getSubjectId(), level.getCode(),
                        level.getName(), level.getStatus(), level.getSortOrder()))
                .toList();
    }
}
