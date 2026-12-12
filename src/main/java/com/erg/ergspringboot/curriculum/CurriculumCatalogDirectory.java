package com.erg.ergspringboot.curriculum;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;

/**
 * Read ports for cross-module subject and level lookups. Callers get immutable views and never the
 * JPA entities or their repositories.
 */
public final class CurriculumCatalogDirectory {

    private CurriculumCatalogDirectory() {
    }

    public record SubjectView(String id, String tenantId, String code, String name, String status, Integer sortOrder) {}

    public record LevelView(
            String id, String tenantId, String subjectId, String code, String name, String status, Integer sortOrder) {}

    public interface Subjects {

        List<SubjectView> findAllById(Collection<String> ids);

        List<SubjectView> findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(String tenantId, String status);

        /**
         * ACTIVE subjects whose lower-cased name matches the LIKE pattern (backslash is the escape character),
         * ordered by sort order, name, id, returning rows {@code offset .. offset + limit}.
         */
        List<SubjectView> searchActiveByName(String tenantId, String likePattern, int offset, int limit);

        List<SubjectView> findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                String tenantId, String status, Pageable pageable);
    }

    public interface Levels {

        List<LevelView> findAllById(Collection<String> ids);

        List<LevelView> findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                String tenantId, Collection<String> subjectIds, String status);

        List<LevelView> findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                String tenantId, Collection<String> subjectIds, String status, Pageable pageable);
    }
}
