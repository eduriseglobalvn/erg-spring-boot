package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.erg.ergspringboot.lms.persistence.ScheduleAccessWindow;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may message whom: a student their classmates and the class's teachers, a teacher the students of those classes.
 * Nothing else — students reach IT through bug reports only. Archived classes grant nothing; inactive teachers,
 * inactive students and preview (test) students are on neither side.
 */
@Component
@Transactional(readOnly = true)
public class ChatAccessPolicy {

    private static final String ACTIVE_STUDENT = "(%1$s.status is null or lower(%1$s.status) in ('active', 'enrolled'))"
            + " and not %1$s.preview";

    private static final String OPEN_CLASS = " upper(coalesce(c.status, '')) <> 'ARCHIVED'";

    /**
     * Whether user %1$s holds a teacher role in tenant %2$s, in either role store: the SQL form of
     * UserRepository.findCalendarTeachersByTenant.
     */
    private static final String HOLDS_TEACHER_ROLE = """
            exists (select 1 from user_roles r
                    where r.user_id = %1$s and r.role_id in ('role_lms_teacher', 'role_lms_subject_teacher')
                    union all
                    select 1 from user_role_assignments ra
                    where ra.user_id = %1$s and ra.tenant_id = %2$s
                      and ra.role_id in ('role_lms_teacher', 'role_lms_subject_teacher')
                      and ra.revoked_at is null and (ra.expires_at is null or ra.expires_at > current_timestamp))
            """;

    /**
     * (academic_class_id, user_id) of everyone who teaches a class: the four sources of
     * ClassroomRepository.findTeacherClassOptions. Homework assigners and lesson teachers also need a teacher role
     * (admins create both); homeroom and class_teachers are explicit designations. Takes the tenant four times, then ScheduleAccessWindow.since().
     * UNION ALL (callers select distinct) so Postgres can push the class or teacher filter into each branch.
     */
    private static final String CLASS_TEACHERS = """
            (select id as academic_class_id, homeroom_teacher_id as user_id from academic_classes where tenant_id = ?
             union all
             select academic_class_id, teacher_user_id from class_teachers where tenant_id = ?
             union all
             select a.academic_class_id, a.assigned_by from lms_assignments a where a.tenant_id = ? and %s
             union all
             select e.academic_class_id, l.teacher_user_id from teaching_schedule_events e
             join teaching_schedule_event_teachers l on l.tenant_id = e.tenant_id and l.event_id = e.id
             where e.tenant_id = ? and e.status = 'PUBLISHED' and e.end_at >= ? and %s) t
            """.formatted(HOLDS_TEACHER_ROLE.formatted("a.assigned_by", "a.tenant_id"),
                    HOLDS_TEACHER_ROLE.formatted("l.teacher_user_id", "e.tenant_id"));

    private static final String ACTIVE_TEACHER = " (u.status is null or lower(u.status) = 'active')";

    private static final String CLASSMATES = """
            select s.auth_user_id as user_id, s.full_name as name, 'STUDENT' as role, c.id as class_id, c.name as label
            from lms_students me
            join academic_classes c on c.tenant_id = me.tenant_id and c.id = me.academic_class_id
            join lms_students s on s.tenant_id = c.tenant_id and s.academic_class_id = c.id
            where me.tenant_id = ? and me.id = ? and %s and %s and %s
              and s.auth_user_id is not null and s.auth_user_id <> me.auth_user_id
            """.formatted(OPEN_CLASS, ACTIVE_STUDENT.formatted("me"), ACTIVE_STUDENT.formatted("s"));

    private static final String MY_TEACHERS = """
            select distinct u.id as user_id, u.full_name as name, 'TEACHER' as role, c.id as class_id, c.name as label
            from lms_students me
            join academic_classes c on c.tenant_id = me.tenant_id and c.id = me.academic_class_id
            join %s on t.academic_class_id = c.id
            join users u on u.tenant_id = me.tenant_id and u.id = t.user_id
            where me.tenant_id = ? and me.id = ? and %s and %s and %s
            """.formatted(CLASS_TEACHERS, OPEN_CLASS, ACTIVE_STUDENT.formatted("me"), ACTIVE_TEACHER);

    private static final String MY_STUDENTS = """
            select distinct s.auth_user_id as user_id, s.full_name as name, 'STUDENT' as role, c.id as class_id,
                   c.name as label
            from %s
            join academic_classes c on c.id = t.academic_class_id
            join lms_students s on s.tenant_id = c.tenant_id and s.academic_class_id = c.id
            join users u on u.tenant_id = c.tenant_id and u.id = t.user_id
            where c.tenant_id = ? and t.user_id = ? and s.auth_user_id is not null and %s and %s and %s
            """.formatted(CLASS_TEACHERS, OPEN_CLASS, ACTIVE_STUDENT.formatted("s"), ACTIVE_TEACHER);

    private static final RowMapper<ChatContact> CONTACT = (rs, row) -> new ChatContact(rs.getString("user_id"),
            rs.getString("name"), rs.getString("role"), rs.getString("class_id"), rs.getString("label"));

    private final JdbcTemplate jdbc;
    private final LmsStudentIdentityLookup identities;

    public ChatAccessPolicy(JdbcTemplate jdbc, LmsStudentIdentityLookup identities) {
        this.jdbc = jdbc;
        this.identities = identities;
    }

    /** One entry per person and shared class. */
    public List<ChatContact> contacts(String tenantId, String userId) {
        StudentIdentity me = identities.byAuthUser(tenantId, userId);
        OffsetDateTime since = ScheduleAccessWindow.since();
        if (!me.exists()) {
            return jdbc.query(MY_STUDENTS, CONTACT, tenantId, tenantId, tenantId, tenantId, since, tenantId, userId);
        }
        return jdbc.query(CLASSMATES + " union all " + MY_TEACHERS, CONTACT,
                tenantId, me.studentId(), tenantId, tenantId, tenantId, tenantId, since, tenantId, me.studentId());
    }

    public boolean canDirect(String tenantId, String fromUserId, String toUserId) {
        return sharedClassId(tenantId, fromUserId, toUserId).isPresent();
    }

    /** The class that lets {@code a} message {@code b}; empty when they may not. */
    public Optional<String> sharedClassId(String tenantId, String a, String b) {
        return contacts(tenantId, a).stream().filter(contact -> contact.userId().equals(b))
                .map(ChatContact::academicClassId).findFirst();
    }

    public boolean isHomeroomTeacher(String tenantId, String userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from academic_classes c"
                + " join users u on u.tenant_id = c.tenant_id and u.id = c.homeroom_teacher_id"
                + " where c.tenant_id = ? and u.id = ? and" + OPEN_CLASS + " and" + ACTIVE_TEACHER + ")",
                Boolean.class, tenantId, userId));
    }

    /** The active homeroom teacher only: this decides who may read reported private messages. */
    public Set<String> homeroomTeacherIds(String tenantId, String academicClassId) {
        return new LinkedHashSet<>(jdbc.queryForList("select u.id from academic_classes c"
                + " join users u on u.tenant_id = c.tenant_id and u.id = c.homeroom_teacher_id"
                + " where c.tenant_id = ? and c.id = ? and" + OPEN_CLASS + " and" + ACTIVE_TEACHER,
                String.class, tenantId, academicClassId));
    }
}
