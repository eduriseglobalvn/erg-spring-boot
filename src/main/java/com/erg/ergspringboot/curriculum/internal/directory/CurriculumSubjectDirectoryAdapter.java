package com.erg.ergspringboot.curriculum.internal.directory;

import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.SubjectView;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubject;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubjectRepository;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/** JPA-backed implementation of the subject read port; delegates one-to-one to the repository. */
@Component
class CurriculumSubjectDirectoryAdapter implements CurriculumCatalogDirectory.Subjects {

    private final CurriculumSubjectRepository subjects;
    private final EntityManager entityManager;

    CurriculumSubjectDirectoryAdapter(CurriculumSubjectRepository subjects, EntityManager entityManager) {
        this.subjects = subjects;
        this.entityManager = entityManager;
    }

    @Override
    public List<SubjectView> searchActiveByName(String tenantId, String likePattern, int offset, int limit) {
        return views(entityManager.createQuery("select s from CurriculumSubject s where s.tenantId = :tenantId"
                        + " and upper(s.status) = 'ACTIVE' and lower(s.name) like :q escape '\\'"
                        + " order by s.sortOrder asc, s.name asc, s.id asc", CurriculumSubject.class)
                .setParameter("tenantId", tenantId).setParameter("q", likePattern)
                .setFirstResult(offset).setMaxResults(limit).getResultList());
    }

    @Override
    public List<SubjectView> findAllById(Collection<String> ids) {
        return views(subjects.findAllById(ids));
    }

    @Override
    public List<SubjectView> findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(String tenantId, String status) {
        return views(subjects.findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(tenantId, status));
    }

    @Override
    public List<SubjectView> findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
            String tenantId, String status, Pageable pageable) {
        return views(subjects.findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(tenantId, status, pageable));
    }

    private static List<SubjectView> views(List<CurriculumSubject> values) {
        return values == null ? null : values.stream()
                .map(subject -> new SubjectView(subject.getId(), subject.getTenantId(), subject.getCode(),
                        subject.getName(), subject.getStatus(), subject.getSortOrder()))
                .toList();
    }
}
