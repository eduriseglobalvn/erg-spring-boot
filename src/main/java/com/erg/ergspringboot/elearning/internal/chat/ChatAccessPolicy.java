package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.erg.ergspringboot.lms.persistence.ScheduleAccessWindow;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may message whom: a student the class's teachers, a teacher the students of those classes. Students never message
 * each other in private (owner decision 31/12/2026): they meet in the class room and in groups a teacher owns.
 * Nothing else — students reach IT through bug reports only. Archived classes grant nothing; inactive teachers,
 * inactive students and preview (test) students are on neither side.
 * While a class is locked ({@link ChatPeerLocks}) that room and those groups are closed to its students as well.
 */
@Component
@Transactional(readOnly = true)
public class ChatAccessPolicy {

    private static final String ACTIVE_STUDENT = "(%1$s.status is null or lower(%1$s.status) in ('active', 'enrolled'))"
            + " and not %1$s.preview";

    static final String OPEN_CLASS = " upper(coalesce(c.status, '')) <> 'ARCHIVED'";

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

    /** Class {@code c} is taught by a user. Takes the parameters of {@link #CLASS_TEACHERS}, then the user. */
    static final String TAUGHT_BY = "c.id in (select t.academic_class_id from " + CLASS_TEACHERS + " where t.user_id = ?)";

    /** Class {@code c} is locked itself, through its school or tenant-wide. */
    private static final String LOCKED_CLASS = """
            exists (select 1 from chat_peer_locks k where k.tenant_id = c.tenant_id and (k.scope = 'TENANT'
              or (k.scope = 'SCHOOL' and k.scope_id = c.school_id) or (k.scope = 'CLASS' and k.scope_id = c.id)))
            """;

    /**
     * The conversations (of :ids) where student :userId may not write to other students: private chats and groups a
     * student owns (made before 31/12/2026) always (with no teacher in it, ChatService hides it as well);
     * the class room and a teacher's group under a lock. A group is
     * locked as soon as one of its students is in a locked class. A student locked by {@link ChatSanctions} may write in
     * no room or group. Teachers and tickets are never locked.
     */
    private static final String LOCKED_FOR_STUDENT = """
            select v.id from chat_conversations v
            join chat_participants me on me.tenant_id = v.tenant_id and me.conversation_id = v.id
              and me.user_id = :userId and me.role = 'STUDENT'
            where v.tenant_id = :tenantId and v.id in (:ids) and (
              (v.kind = 'ROOM' and exists (select 1 from academic_classes c
                 where c.tenant_id = v.tenant_id and c.id = v.academic_class_id and %1$s))
              or (v.kind in ('ROOM', 'GROUP') and exists (select 1 from chat_sanctions x
                 where x.tenant_id = v.tenant_id and x.user_id = me.user_id and %2$s))
              or (v.kind in ('DIRECT', 'GROUP')
                and exists (select 1 from chat_participants o where o.tenant_id = v.tenant_id
                   and o.conversation_id = v.id and o.role = 'STUDENT' and o.user_id <> me.user_id)
                and (v.kind = 'DIRECT' or exists (select 1 from chat_participants owner
                   where owner.tenant_id = v.tenant_id and owner.conversation_id = v.id
                     and owner.user_id = v.created_by and owner.role = 'STUDENT')
                 or exists (select 1 from chat_participants p
                   join lms_students s on s.tenant_id = p.tenant_id and s.auth_user_id = p.user_id
                   join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                   where p.tenant_id = v.tenant_id and p.conversation_id = v.id and p.role = 'STUDENT' and %1$s))))
            """.formatted(LOCKED_CLASS, ChatSanctions.ACTIVE);

    private static final String CLASSMATES = """
            select s.auth_user_id as user_id, s.full_name as name, 'STUDENT' as role, c.id as class_id, c.name as label
            from lms_students me
            join academic_classes c on c.tenant_id = me.tenant_id and c.id = me.academic_class_id
            join lms_students s on s.tenant_id = c.tenant_id and s.academic_class_id = c.id
            where me.tenant_id = ? and me.id = ? and %s and %s and %s
              and s.auth_user_id is not null and s.auth_user_id <> me.auth_user_id
            """.formatted(OPEN_CLASS, ACTIVE_STUDENT.formatted("me"), ACTIVE_STUDENT.formatted("s"));

    private static final String UNLOCKED_CLASSMATES = CLASSMATES + " and not " + LOCKED_CLASS;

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

    /** Cache of {@link #roomPeople}: key {tenantId, userId}, scoped by user. Declared in ElearningCacheDescriptorContributor. */
    public static final String ROOM_PEOPLE_CACHE = "chatRoomPeople";

    private final JdbcTemplate jdbc;
    private final LmsStudentIdentityLookup identities;
    private final Cache roomPeople;

    /** Without a cache: every read goes to the database (tests). */
    public ChatAccessPolicy(JdbcTemplate jdbc, LmsStudentIdentityLookup identities) {
        this(jdbc, identities, (CacheManager) null);
    }

    @Autowired
    public ChatAccessPolicy(JdbcTemplate jdbc, LmsStudentIdentityLookup identities, CacheManager caches) {
        this.jdbc = jdbc;
        this.identities = identities;
        this.roomPeople = caches == null ? null : caches.getCache(ROOM_PEOPLE_CACHE);
    }

    /**
     * Whom the user may see and name now (presence, "@" in discussions), one entry per person and shared class: no
     * classmates while the class is locked. Whom they may message: {@link #messageable}.
     */
    public List<ChatContact> contacts(String tenantId, String userId) {
        return people(tenantId, userId, UNLOCKED_CLASSMATES);
    }

    /** The {@link #contacts} the user may message or put in a group: for a student only teachers. */
    List<ChatContact> messageable(String tenantId, String userId) {
        List<ChatContact> contacts = contacts(tenantId, userId);
        return isStudent(tenantId, userId)
                ? contacts.stream().filter(contact -> !"STUDENT".equals(contact.role())).toList() : contacts;
    }

    boolean isStudent(String tenantId, String userId) {
        return identities.byAuthUser(tenantId, userId).exists();
    }

    /** The same people whether locked or not: class rooms and the reading of reports do not depend on a lock. */
    List<ChatContact> classPeople(String tenantId, String userId) {
        return people(tenantId, userId, CLASSMATES);
    }

    /**
     * {@link #classPeople} as it was at most a few minutes ago, for keeping class rooms in step when a chat list opens: on
     * production that read ran about 3,800 times a day at 28 ms. Only to tell that nothing changed: the caller reads
     * {@link #classPeople} again before it adds or removes anyone. Who may message whom
     * ({@link #messageable}, {@link #canDirect}, {@link #sharedClassId}) always reads the database.
     */
    @SuppressWarnings("unchecked")
    List<ChatContact> roomPeople(String tenantId, String userId) {
        if (roomPeople == null) return classPeople(tenantId, userId);
        return roomPeople.get(List.of(tenantId, userId), () -> classPeople(tenantId, userId));
    }

    /** Of {@code conversationIds}, those a lock closes for this user; always empty for a teacher. */
    Set<String> lockedConversations(String tenantId, String userId, List<String> conversationIds) {
        return new LinkedHashSet<>(new NamedParameterJdbcTemplate(jdbc).queryForList(LOCKED_FOR_STUDENT,
                Map.of("tenantId", tenantId, "userId", userId, "ids", conversationIds), String.class));
    }

    private List<ChatContact> people(String tenantId, String userId, String classmates) {
        StudentIdentity me = identities.byAuthUser(tenantId, userId);
        OffsetDateTime since = ScheduleAccessWindow.since();
        if (!me.exists()) {
            return jdbc.query(MY_STUDENTS, CONTACT, tenantId, tenantId, tenantId, tenantId, since, tenantId, userId);
        }
        return jdbc.query(classmates + " union all " + MY_TEACHERS, CONTACT,
                tenantId, me.studentId(), tenantId, tenantId, tenantId, tenantId, since, tenantId, me.studentId());
    }

    public boolean canDirect(String tenantId, String fromUserId, String toUserId) {
        return messageable(tenantId, fromUserId).stream().anyMatch(contact -> contact.userId().equals(toUserId));
    }

    /** The class {@code a} and {@code b} share, locked or not; empty when there is none. */
    public Optional<String> sharedClassId(String tenantId, String a, String b) {
        return classPeople(tenantId, a).stream().filter(contact -> contact.userId().equals(b))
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
