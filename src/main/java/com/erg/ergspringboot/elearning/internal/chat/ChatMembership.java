package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.utils.IdGenerator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Who is in a conversation: participant rows, GROUP membership and the ROOM of each class. {@link ChatService} decides
 * who may call these and runs them inside its transactions.
 */
final class ChatMembership {

    private static final int MAX_GROUP_MEMBERS = 50;
    private static final int MAX_TITLE = 80;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ChatAccessPolicy policy;
    private final LmsStudentIdentityLookup identities;

    ChatMembership(JdbcTemplate jdbc, ChatAccessPolicy policy, LmsStudentIdentityLookup identities) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.policy = policy;
        this.identities = identities;
    }

    void add(String tenantId, String conversationId, String userId, String role) {
        jdbc.update("insert into chat_participants (tenant_id, conversation_id, user_id, role) values (?, ?, ?, ?)"
                + " on conflict do nothing", tenantId, conversationId, userId, role);
    }

    String role(ChatActor actor) {
        return identities.byAuthUser(actor.tenantId(), actor.userId()).exists() ? "STUDENT" : "TEACHER";
    }

    /** Creates a group owned by the actor (never a student) with at least two of their contacts; returns its id. */
    String createGroup(ChatActor actor, String title, List<String> memberIds) {
        if (policy.isStudent(actor.tenantId(), actor.userId())) {
            throw new ForbiddenException("Students may not create groups.");
        }
        String name = groupTitle(title);
        Map<String, ChatContact> mine = contactsById(actor);
        List<String> members = contactIds(actor, memberIds, mine);
        if (members.size() < 2) throw new BadRequestException("A group needs at least 2 other members.");
        if (members.size() >= MAX_GROUP_MEMBERS) {
            throw new BadRequestException("A group has at most " + MAX_GROUP_MEMBERS + " members.");
        }
        String id = IdGenerator.newId();
        // The class of the first member: whose homeroom teacher reads reported messages.
        jdbc.update("insert into chat_conversations (tenant_id, id, kind, academic_class_id, title, created_by)"
                + " values (?, ?, 'GROUP', ?, ?, ?)", actor.tenantId(), id, mine.get(members.getFirst()).academicClassId(),
                name, actor.userId());
        add(actor.tenantId(), id, actor.userId(), role(actor));
        members.forEach(userId -> add(actor.tenantId(), id, userId, mine.get(userId).role()));
        return id;
    }

    /** Applies a group change (rules: {@link ChatService#updateGroup}); true when the actor left. */
    boolean updateGroup(ChatActor actor, String groupId, String ownerId, String title, List<String> addUserIds,
            List<String> removeUserIds) {
        String tenantId = actor.tenantId();
        String me = actor.userId();
        List<String> remove = removeUserIds == null ? List.of() : removeUserIds.stream().distinct().toList();
        boolean leaving = remove.contains(me);
        boolean manages = title != null || (addUserIds != null && !addUserIds.isEmpty())
                || remove.stream().anyMatch(id -> !id.equals(me));
        if (manages && !me.equals(ownerId)) throw new ForbiddenException("Only the group owner may change it.");
        jdbc.queryForList("select 1 from chat_conversations where tenant_id = ? and id = ? for update", tenantId, groupId);
        if (title != null) {
            jdbc.update("update chat_conversations set title = ? where tenant_id = ? and id = ?", groupTitle(title),
                    tenantId, groupId);
        }
        if (addUserIds != null && !addUserIds.isEmpty()) {
            Map<String, ChatContact> mine = contactsById(actor);
            contactIds(actor, addUserIds, mine).forEach(id -> add(tenantId, groupId, id, mine.get(id).role()));
        }
        if (!remove.isEmpty()) {
            namedJdbc.update("delete from chat_participants where tenant_id = :tenantId and conversation_id = :id"
                    + " and user_id in (:ids)", params(actor).addValue("id", groupId).addValue("ids", remove));
        }
        List<String> left = jdbc.queryForList("select user_id from chat_participants where tenant_id = ?"
                + " and conversation_id = ? order by (role = 'TEACHER') desc, user_id", String.class, tenantId, groupId);
        if (left.size() > MAX_GROUP_MEMBERS) {
            throw new BadRequestException("A group has at most " + MAX_GROUP_MEMBERS + " members.");
        }
        if (left.isEmpty()) {
            jdbc.update("delete from chat_conversations where tenant_id = ? and id = ?", tenantId, groupId);
        } else if (leaving && me.equals(ownerId)) {
            jdbc.update("update chat_conversations set created_by = ? where tenant_id = ? and id = ?", left.getFirst(),
                    tenantId, groupId);
        }
        return leaving;
    }

    private static Map<String, String> classesOf(List<ChatContact> contacts) {
        Map<String, String> classes = new LinkedHashMap<>();
        contacts.forEach(contact -> {
            if (contact.academicClassId() != null) classes.putIfAbsent(contact.academicClassId(), contact.classLabel());
        });
        return classes;
    }

    /**
     * The actor joins the room of each class they share with a contact now (created on first use, named after the
     * class) and leaves the rooms of classes they are no longer in. Usually one read and no write; the class list is
     * remembered for some minutes ({@link ChatAccessPolicy#roomPeople}), so a class change can take that long to show.
     * shortcut: a member is only added when they open their chat, so nobody is notified of a room they never opened;
     * add every class member up front if rooms must reach people who have not opened chat yet.
     */
    void syncRooms(ChatActor actor) {
        Map<String, String> joined = new HashMap<>();
        namedJdbc.query("""
                select c.academic_class_id, c.id from chat_conversations c
                join chat_participants p on p.tenant_id = c.tenant_id and p.conversation_id = c.id and p.user_id = :userId
                where c.tenant_id = :tenantId and c.kind = 'ROOM'
                """, params(actor), rs -> { joined.put(rs.getString(1), rs.getString(2)); });
        // The remembered class list only answers "nothing to do"; whoever joins or leaves a room does so on a fresh read.
        if (classesOf(policy.roomPeople(actor.tenantId(), actor.userId())).keySet().equals(joined.keySet())) return;
        List<ChatContact> contacts = policy.classPeople(actor.tenantId(), actor.userId());
        Map<String, String> classes = classesOf(contacts);
        joined.forEach((classId, roomId) -> {
            if (!classes.containsKey(classId)) {
                jdbc.update("delete from chat_participants where tenant_id = ? and conversation_id = ? and user_id = ?",
                        actor.tenantId(), roomId, actor.userId());
            }
        });
        String role = null;
        for (Map.Entry<String, String> entry : classes.entrySet()) {
            if (joined.containsKey(entry.getKey())) continue;
            String label = Objects.toString(entry.getValue(), "").strip();
            // Class names are usually bare ("9A2"); some already say "Lớp".
            String title = label.toLowerCase(Locale.ROOT).startsWith("lớp") ? label : ("Lớp " + label).strip();
            // A room nobody has written in sorts below every real conversation (and each has its own instant, for paging).
            int created = jdbc.update("""
                    insert into chat_conversations (tenant_id, id, kind, academic_class_id, title, created_by, last_message_at)
                    values (?, ?, 'ROOM', ?, ?, ?, clock_timestamp() - interval '50 years')
                    on conflict (tenant_id, academic_class_id) where kind = 'ROOM' do nothing
                    """, actor.tenantId(), IdGenerator.newId(), entry.getKey(),
                    title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title, actor.userId());
            String roomId = jdbc.queryForObject("select id from chat_conversations where tenant_id = ? and kind = 'ROOM'"
                    + " and academic_class_id = ?", String.class, actor.tenantId(), entry.getKey());
            if (role == null) role = role(actor);
            add(actor.tenantId(), roomId, actor.userId(), role);
            if (created > 0) {
                // Whoever makes the room brings in the class as they see it; anyone missing joins on their own next list.
                jdbc.batchUpdate("insert into chat_participants (tenant_id, conversation_id, user_id, role) values (?, ?, ?, ?)"
                        + " on conflict do nothing", contacts.stream().filter(c -> entry.getKey().equals(c.academicClassId()))
                        .map(c -> new Object[] {actor.tenantId(), roomId, c.userId(), c.role()}).toList());
            }
        }
    }

    private Map<String, ChatContact> contactsById(ChatActor actor) {
        Map<String, ChatContact> byId = new LinkedHashMap<>();
        policy.messageable(actor.tenantId(), actor.userId()).forEach(contact -> byId.putIfAbsent(contact.userId(), contact));
        return byId;
    }

    /** The distinct ids, without the actor; every one must be a contact of the actor. */
    private static List<String> contactIds(ChatActor actor, List<String> userIds, Map<String, ChatContact> contacts) {
        Set<String> ids = new LinkedHashSet<>(userIds == null ? List.of() : userIds);
        ids.remove(actor.userId());
        if (ids.stream().anyMatch(id -> id == null || !contacts.containsKey(id))) {
            throw new ForbiddenException("You may only add your own contacts.");
        }
        return List.copyOf(ids);
    }

    private static String groupTitle(String title) {
        String name = title == null ? "" : title.strip();
        if (name.isEmpty() || name.length() > MAX_TITLE) {
            throw new BadRequestException("title must be 1 to " + MAX_TITLE + " characters.");
        }
        return name;
    }

    private static MapSqlParameterSource params(ChatActor actor) {
        return new MapSqlParameterSource("tenantId", actor.tenantId()).addValue("userId", actor.userId());
    }
}
