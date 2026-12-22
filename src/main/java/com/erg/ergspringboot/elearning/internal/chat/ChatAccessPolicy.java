package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may message whom: a student their classmates and the class's teachers (homeroom or assigned), a teacher the
 * students of those classes. Nothing else — students reach IT through bug reports only. Inactive and preview (test)
 * students are on neither side.
 */
@Component
@Transactional(readOnly = true)
public class ChatAccessPolicy {

    private static final String ACTIVE_STUDENT = "(%1$s.status is null or lower(%1$s.status) in ('active', 'enrolled'))"
            + " and not %1$s.preview";

    /** (academic_class_id, user_id) of every teacher of every class of the tenant; takes the tenant twice. */
    private static final String CLASS_TEACHERS = """
            (select id as academic_class_id, homeroom_teacher_id as user_id from academic_classes
             where tenant_id = ? and homeroom_teacher_id is not null
             union
             select academic_class_id, teacher_user_id from class_teachers where tenant_id = ?) t
            """;

    private static final String ACTIVE_TEACHER = " (u.status is null or lower(u.status) = 'active')";

    private static final String CLASSMATES = """
            select s.auth_user_id as user_id, s.full_name as name, 'STUDENT' as role, c.id as class_id, c.name as label
            from lms_students me
            join academic_classes c on c.tenant_id = me.tenant_id and c.id = me.academic_class_id
            join lms_students s on s.tenant_id = c.tenant_id and s.academic_class_id = c.id
            where me.tenant_id = ? and me.id = ? and %s and %s
              and s.auth_user_id is not null and s.auth_user_id <> me.auth_user_id
            """.formatted(ACTIVE_STUDENT.formatted("me"), ACTIVE_STUDENT.formatted("s"));

    private static final String MY_TEACHERS = """
            select u.id as user_id, u.full_name as name, 'TEACHER' as role, c.id as class_id, c.name as label
            from lms_students me
            join academic_classes c on c.tenant_id = me.tenant_id and c.id = me.academic_class_id
            join %s on t.academic_class_id = c.id
            join users u on u.tenant_id = me.tenant_id and u.id = t.user_id
            where me.tenant_id = ? and me.id = ? and %s and %s
            """.formatted(CLASS_TEACHERS, ACTIVE_STUDENT.formatted("me"), ACTIVE_TEACHER);

    private static final String MY_STUDENTS = """
            select s.auth_user_id as user_id, s.full_name as name, 'STUDENT' as role, c.id as class_id, c.name as label
            from %s
            join academic_classes c on c.id = t.academic_class_id
            join lms_students s on s.tenant_id = c.tenant_id and s.academic_class_id = c.id
            where c.tenant_id = ? and t.user_id = ? and s.auth_user_id is not null and %s
            """.formatted(CLASS_TEACHERS, ACTIVE_STUDENT.formatted("s"));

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
        if (!me.exists()) {
            return jdbc.query(MY_STUDENTS, CONTACT, tenantId, tenantId, tenantId, userId);
        }
        return jdbc.query(CLASSMATES + " union all " + MY_TEACHERS, CONTACT,
                tenantId, me.studentId(), tenantId, tenantId, tenantId, me.studentId());
    }

    public boolean canDirect(String tenantId, String fromUserId, String toUserId) {
        return sharedClassId(tenantId, fromUserId, toUserId).isPresent();
    }

    /** The class that lets {@code a} message {@code b}; empty when they may not. */
    public Optional<String> sharedClassId(String tenantId, String a, String b) {
        return contacts(tenantId, a).stream().filter(contact -> contact.userId().equals(b))
                .map(ChatContact::academicClassId).findFirst();
    }

    /** Active homeroom and assigned teachers of the class. */
    public Set<String> homeroomTeacherIds(String tenantId, String academicClassId) {
        return new LinkedHashSet<>(jdbc.queryForList("select u.id from " + CLASS_TEACHERS
                + " join users u on u.tenant_id = ? and u.id = t.user_id where t.academic_class_id = ? and"
                + ACTIVE_TEACHER, String.class, tenantId, tenantId, tenantId, academicClassId));
    }
}
