package com.erg.ergspringboot.lms.persistence;

import com.erg.ergspringboot.lms.persistence.projection.ClassOptionProjection;
import com.erg.ergspringboot.lms.persistence.projection.ClassWorkspaceProjection;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClassroomRepository extends JpaRepository<Classroom, String> {

    List<Classroom> findTop500ByTenantIdOrderByNameAsc(String tenantId);

    long countByTenantIdAndSchoolIdAndStatusIgnoreCase(String tenantId, String schoolId, String status);

    long countByTenantIdAndSchoolId(String tenantId, String schoolId);

    List<Classroom> findByTenantIdOrderByNameAsc(String tenantId);

    List<Classroom> findByTenantIdAndSchoolIdOrderByNameAsc(String tenantId, String schoolId);

    boolean existsByTenantIdAndSchoolIdAndNameIgnoreCaseAndAcademicYear(
            String tenantId, String schoolId, String name, String academicYear);

    List<Classroom> findByTenantIdAndSchoolIdOrderByNameAsc(
            String tenantId, String schoolId, Pageable pageable);

    List<Classroom> findByTenantIdAndSchoolIdInOrderByNameAsc(String tenantId, Collection<String> schoolIds);

    List<Classroom> findByTenantIdAndSchoolIdInOrderByNameAsc(
            String tenantId, Collection<String> schoolIds, Pageable pageable);

    List<Classroom> findByTenantIdAndGradeInOrderByNameAsc(String tenantId, Collection<String> grades);

    List<Classroom> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    java.util.Optional<Classroom> findByTenantIdAndId(String tenantId, String id);

    @Query("""
            select distinct classroom.schoolId
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.schoolId is not null
              and classroom.schoolId <> ''
            order by classroom.schoolId asc
            """)
    List<String> findDistinctSchoolIdsByTenant(String tenantId);

    @Query("""
            select distinct classroom.homeroomTeacherId
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.homeroomTeacherId is not null
              and classroom.homeroomTeacherId <> ''
            order by classroom.homeroomTeacherId asc
            """)
    List<String> findHomeroomTeacherIdsByTenant(String tenantId);

    @Query("""
            select distinct classroom.homeroomTeacherId
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.homeroomTeacherId is not null
              and classroom.homeroomTeacherId <> ''
            order by classroom.homeroomTeacherId asc
            """)
    List<String> findHomeroomTeacherIdsByTenant(String tenantId, Pageable pageable);

    @Query("""
            select distinct classroom.homeroomTeacherId
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.schoolId in :schoolIds
              and classroom.homeroomTeacherId is not null
              and classroom.homeroomTeacherId <> ''
            order by classroom.homeroomTeacherId asc
            """)
    List<String> findHomeroomTeacherIdsByTenantAndSchoolIds(String tenantId, Collection<String> schoolIds);

    @Query("""
            select distinct classroom.homeroomTeacherId
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.schoolId in :schoolIds
              and classroom.homeroomTeacherId is not null
              and classroom.homeroomTeacherId <> ''
            order by classroom.homeroomTeacherId asc
            """)
    List<String> findHomeroomTeacherIdsByTenantAndSchoolIds(
            String tenantId, Collection<String> schoolIds, Pageable pageable);

    @Query("""
            select distinct classroom.schoolId
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.schoolId is not null
              and classroom.schoolId <> ''
              and (
                    classroom.homeroomTeacherId = :userId
                    or exists (
                        select 1
                        from ClassTeacher classTeacher
                        where classTeacher.tenantId = :tenantId
                          and classTeacher.academicClassId = classroom.id
                          and classTeacher.teacherUserId = :userId
                    )
                    or exists (
                        select 1
                        from Assignment assignment
                        where assignment.tenantId = :tenantId
                          and assignment.academicClassId = classroom.id
                          and assignment.assignedBy = :userId
                    )
                    or exists (
                        select 1
                        from CalendarEvent event
                        where event.tenantId = :tenantId
                          and event.academicClassId = classroom.id
                          and event.status = 'PUBLISHED'
                          and event.endAt >= :#{T(com.erg.ergspringboot.lms.persistence.ScheduleAccessWindow).since()}
                          and exists (
                              select 1
                              from CalendarEventTeacher link
                              where link.eventId = event.id
                                and link.teacherUserId = :userId
                          )
                    )
              )
            order by classroom.schoolId asc
            """)
    List<String> findTeacherManagedSchoolIds(String tenantId, String userId);

    @Query("""
            select distinct new com.erg.ergspringboot.lms.persistence.projection.ClassOptionProjection(
                classroom.id,
                classroom.schoolId,
                classroom.name,
                classroom.grade,
                classroom.academicYear,
                classroom.status
            )
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and (
                    classroom.homeroomTeacherId = :teacherId
                    or exists (
                        select 1
                        from ClassTeacher classTeacher
                        where classTeacher.tenantId = :tenantId
                          and classTeacher.academicClassId = classroom.id
                          and classTeacher.teacherUserId = :teacherId
                    )
                    or exists (
                        select 1
                        from Assignment assignment
                        where assignment.tenantId = :tenantId
                          and assignment.academicClassId = classroom.id
                          and assignment.assignedBy = :teacherId
                    )
                    or exists (
                        select 1
                        from CalendarEvent event
                        where event.tenantId = :tenantId
                          and event.academicClassId = classroom.id
                          and event.status = 'PUBLISHED'
                          and event.endAt >= :#{T(com.erg.ergspringboot.lms.persistence.ScheduleAccessWindow).since()}
                          and exists (
                              select 1
                              from CalendarEventTeacher link
                              where link.eventId = event.id
                                and link.teacherUserId = :teacherId
                          )
                    )
              )
            order by classroom.name asc
            """)
    List<ClassOptionProjection> findTeacherClassOptions(String tenantId, String teacherId);

    @Query(
            value = """
                    select new com.erg.ergspringboot.lms.persistence.projection.ClassWorkspaceProjection(
                        classroom.id,
                        classroom.schoolId,
                        classroom.name,
                        classroom.grade,
                        classroom.academicYear,
                        classroom.status,
                        classroom.homeroomTeacherId,
                        (
                            select count(student.id)
                            from Student student
                            where student.tenantId = :tenantId
                              and student.academicClassId = classroom.id
                              and student.preview = false
                              and upper(coalesce(student.status, '')) <> 'INACTIVE'
                        ),
                        (
                            select count(assignment.id)
                            from Assignment assignment
                            where assignment.tenantId = :tenantId
                              and assignment.academicClassId = classroom.id
                        ),
                        classroom.updatedAt
                    )
                    from Classroom classroom
                    where classroom.tenantId = :tenantId
                      and classroom.schoolId = :schoolId
                      and (:status is null or lower(classroom.status) = :status)
                    order by classroom.name asc
                    """,
            countQuery = """
                    select count(classroom.id)
                    from Classroom classroom
                    where classroom.tenantId = :tenantId
                      and classroom.schoolId = :schoolId
                      and (:status is null or lower(classroom.status) = :status)
                    """
    )
    Page<ClassWorkspaceProjection> findSchoolClassWorkspaces(
            String tenantId,
            String schoolId,
            String status,
            Pageable pageable
    );

    @Query("""
            select new com.erg.ergspringboot.lms.persistence.projection.ClassWorkspaceProjection(
                classroom.id,
                classroom.schoolId,
                classroom.name,
                classroom.grade,
                classroom.academicYear,
                classroom.status,
                classroom.homeroomTeacherId,
                (
                    select count(student.id)
                    from Student student
                    where student.tenantId = :tenantId
                      and student.academicClassId = classroom.id
                      and student.preview = false
                      and upper(coalesce(student.status, '')) <> 'INACTIVE'
                ),
                (
                    select count(assignment.id)
                    from Assignment assignment
                    where assignment.tenantId = :tenantId
                      and assignment.academicClassId = classroom.id
                ),
                classroom.updatedAt
            )
            from Classroom classroom
            where classroom.tenantId = :tenantId
              and classroom.id = :classId
              and (:schoolId is null or classroom.schoolId = :schoolId)
            """)
    Optional<ClassWorkspaceProjection> findClassWorkspace(
            String tenantId,
            String classId,
            String schoolId
    );
}
