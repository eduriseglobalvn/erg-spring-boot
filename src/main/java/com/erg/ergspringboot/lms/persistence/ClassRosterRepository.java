package com.erg.ergspringboot.lms.persistence;

import com.erg.ergspringboot.lms.persistence.projection.StudentRosterProjection;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** The students of several classes in one statement; the same students and order as {@link StudentRepository#findClassRoster} with status "active". */
public interface ClassRosterRepository extends Repository<Student, String> {

    String NEWEST_ATTEMPT = """
             from Attempt latest
                 join Assignment latestAssignment
                     on latestAssignment.tenantId = latest.tenantId
                     and latestAssignment.id = latest.assignmentId
                 where latest.tenantId = student.tenantId
                   and latest.studentId = student.id
                   and (latestAssignment.academicClassId = student.academicClassId
                        or latest.classId = student.academicClassId)
                 order by latest.startedAt desc nulls last, latest.id desc
                 limit 1)
            """;

    /** The newest attempt is looked up only with {@code progress}: a picker needs names, not two lookups per student. */
    @Query("""
            select new com.erg.ergspringboot.lms.persistence.projection.StudentRosterProjection(
                student.id, student.schoolId, student.academicClassId, student.studentCode, student.fullName,
                student.username, student.authUserId, student.email, student.status, student.updatedAt,
                (case when :progress = true then (select latestAssignment.title""" + NEWEST_ATTEMPT + """
                    else null end),
                (case when :progress = true then (select latest.status""" + NEWEST_ATTEMPT + """
                    else null end),
                (case when upper(student.status) <> 'PENDING_APPROVAL' and exists (
                    select 1 from User login where login.id = student.authUserId
                      and upper(login.status) = 'INACTIVE') then true else false end),
                student.withdrawalRequestedAt,
                student.withdrawalReason
            )
            from Student student
            where student.tenantId = :tenantId
              and student.academicClassId in :classIds
              and student.preview = false
              and (lower(student.status) = 'active' or student.status is null
                   or upper(student.status) in ('ENROLLED', 'PENDING_APPROVAL', 'AT_RISK'))
            order by\s""" + StudentRepository.GIVEN_NAME_ORDER + ", student.studentCode asc")
    List<StudentRosterProjection> findRosters(String tenantId, Collection<String> classIds, boolean progress);
}
