package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.lms.LmsClassDirectory;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/** JPA-backed implementation of the classroom read port; delegates one-to-one to the repository. */
@Component
class LmsClassDirectoryAdapter implements LmsClassDirectory {

    private final ClassroomRepository classrooms;
    private final EntityManager entityManager;

    LmsClassDirectoryAdapter(ClassroomRepository classrooms, EntityManager entityManager) {
        this.classrooms = classrooms;
        this.entityManager = entityManager;
    }

    @Override
    public List<ClassroomView> searchByName(
            String tenantId, Collection<String> schoolIds, String likePattern, int offset, int limit) {
        return views(entityManager.createQuery("select c from Classroom c where c.tenantId = :tenantId"
                        + " and c.schoolId in :schoolIds and lower(c.name) like :q escape '\\'"
                        + " order by c.name asc, c.id asc", Classroom.class)
                .setParameter("tenantId", tenantId).setParameter("schoolIds", schoolIds).setParameter("q", likePattern)
                .setFirstResult(offset).setMaxResults(limit).getResultList());
    }

    @Override
    public List<ClassroomView> findAllById(Collection<String> ids) {
        return views(classrooms.findAllById(ids));
    }

    @Override
    public List<ClassroomView> findByTenantIdAndSchoolIdOrderByNameAsc(String tenantId, String schoolId) {
        return views(classrooms.findByTenantIdAndSchoolIdOrderByNameAsc(tenantId, schoolId));
    }

    @Override
    public List<ClassroomView> findByTenantIdAndSchoolIdInOrderByNameAsc(String tenantId, Collection<String> schoolIds) {
        return views(classrooms.findByTenantIdAndSchoolIdInOrderByNameAsc(tenantId, schoolIds));
    }

    @Override
    public List<ClassroomView> findByTenantIdAndSchoolIdInOrderByNameAsc(
            String tenantId, Collection<String> schoolIds, Pageable pageable) {
        return views(classrooms.findByTenantIdAndSchoolIdInOrderByNameAsc(tenantId, schoolIds, pageable));
    }

    @Override
    public List<String> findHomeroomTeacherIdsByTenant(String tenantId) {
        return classrooms.findHomeroomTeacherIdsByTenant(tenantId);
    }

    @Override
    public List<String> findHomeroomTeacherIdsByTenant(String tenantId, Pageable pageable) {
        return classrooms.findHomeroomTeacherIdsByTenant(tenantId, pageable);
    }

    @Override
    public List<String> findHomeroomTeacherIdsByTenantAndSchoolIds(String tenantId, Collection<String> schoolIds) {
        return classrooms.findHomeroomTeacherIdsByTenantAndSchoolIds(tenantId, schoolIds);
    }

    @Override
    public List<String> findHomeroomTeacherIdsByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds, Pageable pageable) {
        return classrooms.findHomeroomTeacherIdsByTenantAndSchoolIds(tenantId, schoolIds, pageable);
    }

    private static List<ClassroomView> views(List<Classroom> values) {
        return values == null ? null : values.stream().map(LmsClassDirectoryAdapter::view).toList();
    }

    private static ClassroomView view(Classroom classroom) {
        return new ClassroomView(classroom.getId(), classroom.getTenantId(), classroom.getSchoolId(),
                classroom.getName(), classroom.getGrade(), classroom.getAcademicYear(), classroom.getStatus(),
                classroom.getHomeroomTeacherId());
    }
}
