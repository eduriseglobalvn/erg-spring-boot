package com.erg.ergspringboot.lms;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;

/**
 * Read port for cross-module classroom lookups. Callers get {@link ClassroomView} values and never
 * the JPA entity or its repository.
 */
public interface LmsClassDirectory {

    record ClassroomView(
            String id,
            String tenantId,
            String schoolId,
            String name,
            String grade,
            String academicYear,
            String status,
            String homeroomTeacherId) {}

    List<ClassroomView> findAllById(Collection<String> ids);

    List<ClassroomView> findByTenantIdAndSchoolIdOrderByNameAsc(String tenantId, String schoolId);

    List<ClassroomView> findByTenantIdAndSchoolIdInOrderByNameAsc(String tenantId, Collection<String> schoolIds);

    List<ClassroomView> findByTenantIdAndSchoolIdInOrderByNameAsc(
            String tenantId, Collection<String> schoolIds, Pageable pageable);

    /**
     * Classrooms of the given schools whose lower-cased name matches the LIKE pattern (backslash is the
     * escape character), ordered by name then id, returning rows {@code offset .. offset + limit}.
     */
    List<ClassroomView> searchByName(
            String tenantId, Collection<String> schoolIds, String likePattern, int offset, int limit);

    List<String> findHomeroomTeacherIdsByTenant(String tenantId);

    List<String> findHomeroomTeacherIdsByTenant(String tenantId, Pageable pageable);

    List<String> findHomeroomTeacherIdsByTenantAndSchoolIds(String tenantId, Collection<String> schoolIds);

    List<String> findHomeroomTeacherIdsByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds, Pageable pageable);
}
