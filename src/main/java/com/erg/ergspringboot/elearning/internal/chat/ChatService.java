package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.AttachmentView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ParticipantView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReactionView;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.utils.IdGenerator;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * DIRECT conversations (who may write: {@link ChatAccessPolicy}) and SUPPORT tickets (the requester and support staff).
 * A participant reads their conversation, unless only students are in it; support staff also read every SUPPORT one.
 * Everyone else gets "not found".
 * A STAFF participant row counts only while the caller is still support staff.
 */
@Service
public class ChatService {

    private static final String DIRECT = "DIRECT";
    private static final String SUPPORT = "SUPPORT";
    /** A group someone made: its creator manages it. */
    private static final String GROUP = "GROUP";
    /** The room of a class: everyone who is in the class now, synced when they list their conversations. */
    private static final String ROOM = "ROOM";
    private static final Set<String> KINDS = Set.of(DIRECT, SUPPORT, GROUP, ROOM);
    private static final String HEART = "\u2764\uFE0F";
    /** Thumbs up, heart, joy, surprise, sad, angry: one per user and message. */
    private static final List<String> REACTIONS = List.of("\uD83D\uDC4D", HEART, "\uD83D\uDE02", "\uD83D\uDE2E",
            "\uD83D\uDE22", "\uD83D\uDE21");
    private static final int MAX_BODY = 4000;
    private static final int MAX_ATTACHMENTS = 3;
    private static final int MESSAGES_PER_MINUTE = 20;

    /**
     * Conversation {@code c} is a private chat or group with only students in it: hidden from them since 31/12/2026
     * (owner decision). The rows stay, as homeroom teachers still handle reports of those messages.
     */
    private static final String STUDENTS_ONLY = """
             (c.kind in ('DIRECT', 'GROUP') and not exists (select 1 from chat_participants o
                where o.tenant_id = c.tenant_id and o.conversation_id = c.id and o.role <> 'STUDENT'))
            """;

    private static final String CONVERSATION_SELECT = """
            select c.id, c.kind, c.support_status, c.assignee_user_id, c.created_by, c.last_message_at, c.title
            from chat_conversations c
            """;

    private static final String MESSAGE_SELECT = """
            select m.id, m.conversation_id, m.sender_id, m.body, m.attachment_ids::text attachment_ids, m.link::text link,
                   m.created_at,
                   (select coalesce(json_agg(json_build_object('id', a.id, 'url', a.url, 'width', a.width,
                            'height', a.height) order by x.ord), '[]')::text
                      from jsonb_array_elements_text(m.attachment_ids) with ordinality x(id, ord)
                      join media_assets a on a.tenant_id = m.tenant_id and a.id = x.id) attachments,
                   (select count(*) from chat_message_reactions r
                     where r.tenant_id = m.tenant_id and r.message_id = m.id) heart_count,
                   exists (select 1 from chat_message_reactions r
                     where r.tenant_id = m.tenant_id and r.message_id = m.id and r.user_id = :userId) hearted,
                   (select coalesce(json_agg(json_build_object('emoji', g.emoji, 'count', g.n)
                            order by g.n desc, g.emoji), '[]')::text
                      from (select r.emoji, count(*) n from chat_message_reactions r
                             where r.tenant_id = m.tenant_id and r.message_id = m.id group by r.emoji) g) reactions,
                   (select r.emoji from chat_message_reactions r
                     where r.tenant_id = m.tenant_id and r.message_id = m.id and r.user_id = :userId) my_reaction
            from chat_messages m
            where m.tenant_id = :tenantId
            """;

    /** The messages of others after the caller's read position, per participant row. */
    private static final String UNREAD = """
            from chat_participants p
            join chat_messages m on m.tenant_id = p.tenant_id and m.conversation_id = p.conversation_id
              and m.sender_id <> p.user_id
            left join chat_messages r on r.tenant_id = p.tenant_id and r.id = p.last_read_message_id
            where p.tenant_id = :tenantId and p.user_id = :userId
              and (r.id is null or (m.created_at, m.id) > (r.created_at, r.id))
              and m.created_at >= coalesce(r.created_at, '-infinity') -- the same bound, as the index can seek to it
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ChatAccessPolicy policy;
    private final ChatMembership membership;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;

    public ChatService(JdbcTemplate jdbc, ChatAccessPolicy policy, LmsStudentIdentityLookup identities,
            ApplicationEventPublisher events, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.policy = policy;
        this.membership = new ChatMembership(jdbc, policy, identities);
        this.events = events;
        this.mapper = mapper;
    }

    @Transactional
    public ConversationView openDirect(ChatActor actor, String otherUserId) {
        String tenantId = actor.tenantId();
        String me = actor.userId();
        ChatContact other = contact(tenantId, me, otherUserId);
        ChatContact mine = other == null ? null : contact(tenantId, otherUserId, me);
        if (mine == null) throw new ForbiddenException("You may not message this user.");
        String key = me.compareTo(otherUserId) < 0 ? me + ":" + otherUserId : otherUserId + ":" + me;
        String id = IdGenerator.newId();
        // A concurrent open of the same pair waits on the unique index, inserts nothing and reads the winner's row.
        int created = jdbc.update("""
                insert into chat_conversations (tenant_id, id, kind, academic_class_id, direct_key, created_by)
                values (?, ?, 'DIRECT', ?, ?, ?) on conflict (tenant_id, direct_key) where kind = 'DIRECT' do nothing
                """, tenantId, id, other.academicClassId(), key, me);
        if (created == 1) {
            membership.add(tenantId, id, me, mine.role());
            membership.add(tenantId, id, otherUserId, other.role());
        } else {
            id = jdbc.queryForObject("select id from chat_conversations where tenant_id = ? and kind = 'DIRECT'"
                    + " and direct_key = ?", String.class, tenantId, key);
        }
        return conversation(actor, id);
    }

    @Transactional
    public ConversationView createSupport(ChatActor actor, String body, List<String> attachmentIds, JsonNode context,
            String idempotencyKey) {
        Draft draft = draft(body, attachmentIds, null, idempotencyKey);
        String contextJson = json(context, "context", 4000);
        lockSender(actor);
        MessageView sent = sentWithKey(actor, draft.key());
        if (sent != null) {
            ConversationRow row = requireVisible(actor, sent.conversationId());
            if (!SUPPORT.equals(row.kind())) throw new BadRequestException("idempotencyKey was already used.");
            return conversation(actor, row.id());
        }
        requireOwnImages(actor, draft.attachmentIds());
        requireWithinRate(actor);
        String id = IdGenerator.newId();
        jdbc.update("""
                insert into chat_conversations (tenant_id, id, kind, support_status, support_context, created_by)
                values (?, ?, 'SUPPORT', 'OPEN', cast(? as jsonb), ?)
                """, actor.tenantId(), id, contextJson, actor.userId());
        membership.add(actor.tenantId(), id, actor.userId(), membership.role(actor));
        append(actor, id, draft);
        return conversation(actor, id);
    }

    /**
     * The actor's own conversations, newest first. {@code cursor} is the previous page's last {@code lastMessageAt}.
     * Also puts the actor in the room of each class they are in now, and out of the rooms of classes they left.
     */
    @Transactional
    public List<ConversationView> list(ChatActor actor, String kind, String cursor, int limit) {
        String wanted = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase(Locale.ROOT);
        if (wanted != null && !KINDS.contains(wanted)) {
            throw new BadRequestException("kind must be DIRECT, SUPPORT, GROUP or ROOM.");
        }
        membership.syncRooms(actor);
        // shortcut: a timestamp-only cursor skips rows sharing the page's last microsecond; add the id if that happens.
        List<ConversationRow> rows = namedJdbc.query(CONVERSATION_SELECT + """
                join chat_participants p on p.tenant_id = c.tenant_id and p.conversation_id = c.id and p.user_id = :userId
                  and (p.role <> 'STAFF' or :staff)
                where c.tenant_id = :tenantId and (cast(:kind as varchar) is null or c.kind = :kind)
                  and (cast(:before as timestamptz) is null or c.last_message_at < :before)
                  and not """ + STUDENTS_ONLY + """
                order by c.last_message_at desc, c.id desc limit :limit
                """, params(actor).addValue("kind", wanted).addValue("before", parseCursor(cursor))
                        .addValue("limit", pageSize(limit)), this::mapConversation);
        return views(actor, rows);
    }

    @Transactional(readOnly = true)
    public List<ChatContact> contacts(ChatActor actor) {
        return policy.contacts(actor.tenantId(), actor.userId());
    }

    /** Unread messages in all the actor's conversations. */
    @Transactional(readOnly = true)
    public int unreadCount(ChatActor actor) {
        return namedJdbc.queryForObject("select count(*) " + UNREAD + " and (p.role <> 'STAFF' or :staff)"
                + " and not exists (select 1 from chat_conversations c where c.tenant_id = p.tenant_id"
                + " and c.id = p.conversation_id and" + STUDENTS_ONLY + ")", params(actor), Integer.class);
    }

    @Transactional(readOnly = true)
    public boolean presenceHidden(ChatActor actor) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from chat_user_settings"
                + " where tenant_id = ? and user_id = ? and hide_presence)",
                Boolean.class, actor.tenantId(), actor.userId()));
    }

    @Transactional
    public void setPresenceHidden(ChatActor actor, boolean hidden) {
        int changed = jdbc.update("""
                insert into chat_user_settings (tenant_id, user_id, hide_presence) values (?, ?, ?)
                on conflict (tenant_id, user_id) do update set hide_presence = excluded.hide_presence
                  where chat_user_settings.hide_presence <> excluded.hide_presence
                """, actor.tenantId(), actor.userId(), hidden);
        if (changed == 1) events.publishEvent(new ChatPresenceHiddenChanged(actor.tenantId(), actor.userId(), hidden));
    }

    /** "Not found" unless the actor may read the conversation; for the realtime channels. */
    @Transactional(readOnly = true)
    public void requireReadable(ChatActor actor, String conversationId) {
        requireVisible(actor, conversationId);
    }

    /** Oldest first; the page that ends just before {@code beforeMessageId}, or the latest one. */
    @Transactional(readOnly = true)
    public List<MessageView> messages(ChatActor actor, String conversationId, String beforeMessageId, int limit) {
        requireVisible(actor, conversationId);
        String before = beforeMessageId == null || beforeMessageId.isBlank() ? ""
                : """
                   and (m.created_at, m.id) < (select b.created_at, b.id from chat_messages b
                        where b.tenant_id = :tenantId and b.conversation_id = :conversationId and b.id = :before)
                  """;
        return namedJdbc.query(MESSAGE_SELECT + " and m.conversation_id = :conversationId" + before
                + " order by m.created_at desc, m.id desc limit :limit",
                params(actor).addValue("conversationId", conversationId).addValue("before", beforeMessageId)
                        .addValue("limit", pageSize(limit)), this::mapMessage).reversed();
    }

    @Transactional
    public MessageView send(ChatActor actor, String conversationId, String body, List<String> attachmentIds, JsonNode link,
            String idempotencyKey) {
        ConversationRow row = requireVisible(actor, conversationId);
        Draft draft = draft(body, attachmentIds, link, idempotencyKey);
        lockSender(actor);
        MessageView sent = sentWithKey(actor, draft.key());
        if (sent != null) {
            if (!sent.conversationId().equals(row.id())) throw new BadRequestException("idempotencyKey was already used.");
            return sent;
        }
        requireWritable(actor, row);
        requireOwnImages(actor, draft.attachmentIds());
        requireWithinRate(actor);
        if (SUPPORT.equals(row.kind()) && actor.supportStaff() && !actor.userId().equals(row.createdBy())) {
            membership.add(actor.tenantId(), row.id(), actor.userId(), "STAFF");
            jdbc.update("""
                    update chat_conversations set assignee_user_id = coalesce(assignee_user_id, ?)
                    where tenant_id = ? and id = ?
                    """, actor.userId(), actor.tenantId(), row.id());
            // Conditional on the row, not on the earlier read: two first replies announce the change once.
            if (jdbc.update("update chat_conversations set support_status = 'IN_PROGRESS'"
                    + " where tenant_id = ? and id = ? and support_status = 'OPEN'", actor.tenantId(), row.id()) == 1) {
                events.publishEvent(new ChatSupportStatusChanged(actor.tenantId(), row.id(), "IN_PROGRESS",
                        row.createdBy(), actor.userId()));
            }
        }
        return append(actor, row.id(), draft);
    }

    /** Moves the actor's read position forward, never back; does nothing for staff who have not joined the ticket. */
    @Transactional
    public void markRead(ChatActor actor, String conversationId, String messageId) {
        requireVisible(actor, conversationId);
        if (!message(actor, messageId).conversationId().equals(conversationId)) {
            throw new ResourceNotFoundException("Message was not found.");
        }
        int moved = jdbc.update("""
                update chat_participants p set last_read_message_id = ?, last_read_at = now()
                where p.tenant_id = ? and p.conversation_id = ? and p.user_id = ? and not exists (
                    select 1 from chat_messages cur join chat_messages nxt on nxt.tenant_id = cur.tenant_id and nxt.id = ?
                    where cur.tenant_id = p.tenant_id and cur.id = p.last_read_message_id
                      and (cur.created_at, cur.id) >= (nxt.created_at, nxt.id))
                """, messageId, actor.tenantId(), conversationId, actor.userId(), messageId);
        if (moved == 1) {
            events.publishEvent(new ChatMessageRead(actor.tenantId(), conversationId, actor.userId(), messageId));
        }
    }

    /** The heart of older clients: a reaction like any other. */
    @Transactional
    public MessageView setHeart(ChatActor actor, String messageId, boolean on) {
        return react(actor, messageId, on ? HEART : null);
    }

    /** Sets, changes or (blank {@code emoji}) removes the actor's one reaction to a message. */
    @Transactional
    public MessageView react(ChatActor actor, String messageId, String emoji) {
        String wanted = emoji == null || emoji.isBlank() ? null : emoji.strip();
        if (wanted != null && !REACTIONS.contains(wanted)) throw new BadRequestException("emoji is not allowed.");
        MessageView message = message(actor, messageId);
        requireWritable(actor, requireVisible(actor, message.conversationId()));
        int changed = wanted == null
                ? jdbc.update("delete from chat_message_reactions where tenant_id = ? and message_id = ? and user_id = ?",
                        actor.tenantId(), messageId, actor.userId())
                : jdbc.update("""
                        insert into chat_message_reactions (tenant_id, message_id, user_id, emoji) values (?, ?, ?, ?)
                        on conflict (tenant_id, message_id, user_id) do update set emoji = excluded.emoji
                          where chat_message_reactions.emoji <> excluded.emoji
                        """, actor.tenantId(), messageId, actor.userId(), wanted);
        MessageView updated = message(actor, messageId);
        if (changed == 1) {
            events.publishEvent(new ChatReactionChanged(actor.tenantId(), updated.conversationId(), messageId,
                    actor.userId(), updated.heartCount(), wanted != null, updated.reactions(), wanted));
        }
        return updated;
    }

    /**
     * A group of a teacher and at least two of their contacts; the teacher owns it. Students may not make groups.
     * shortcut: no cap on how many groups one user makes; add one if groups are abused.
     */
    @Transactional
    public ConversationView createGroup(ChatActor actor, String title, List<String> memberIds) {
        lockSender(actor);
        return conversation(actor, membership.createGroup(actor, title, memberIds));
    }

    /**
     * The owner renames a group, adds their contacts and removes members; anyone removes themself to leave (then the
     * result is null). An owner who leaves hands the group to a teacher in it, else to another member; the last one
     * out deletes it. A null {@code title} or list leaves that alone.
     * shortcut: a removed member's open chat socket keeps receiving until it reconnects; kick the subscription if that matters.
     */
    @Transactional
    public ConversationView updateGroup(ChatActor actor, String conversationId, String title, List<String> addUserIds,
            List<String> removeUserIds) {
        ConversationRow row = requireVisible(actor, conversationId);
        if (!GROUP.equals(row.kind())) throw new BadRequestException("Not a group.");
        if (title != null) requireWritable(actor, row); // a title reaches the members like a message
        boolean leaving = membership.updateGroup(actor, row.id(), row.createdBy(), title, addUserIds, removeUserIds);
        return leaving ? null : conversation(actor, row.id());
    }

    /** One open report per reporter and message. */
    @Transactional
    public void report(ChatActor actor, String messageId, String reason) {
        requireVisible(actor, message(actor, messageId).conversationId());
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty() || text.length() > 1000) throw new BadRequestException("reason must be 1 to 1000 characters.");
        lockSender(actor);
        jdbc.update("""
                insert into chat_message_reports (tenant_id, id, message_id, reporter_id, reason)
                select ?, ?, ?, ?, ? where not exists (select 1 from chat_message_reports
                    where tenant_id = ? and message_id = ? and reporter_id = ? and resolved_at is null)
                """, actor.tenantId(), IdGenerator.newId(), messageId, actor.userId(), text,
                actor.tenantId(), messageId, actor.userId());
    }

    /** An upload (committed or not) is the actor's to commit only if they presigned it. */
    @Transactional(readOnly = true)
    public void requireOwnUpload(ChatActor actor, String mediaId) {
        if (namedJdbc.queryForList("select id from media_assets"
                + " where tenant_id = :tenantId and uploaded_by = :userId and id = :id",
                params(actor).addValue("id", mediaId), String.class).isEmpty()) {
            throw new ResourceNotFoundException("media asset not found");
        }
    }

    /** LCMS answered a presign with an existing asset; if it is someone else's, the actor may now attach it too. */
    @Transactional
    public void grantDedupedUpload(ChatActor actor, String mediaId) {
        namedJdbc.update("""
                insert into chat_media_grants (tenant_id, media_asset_id, user_id)
                select tenant_id, id, :userId from media_assets
                where tenant_id = :tenantId and id = :id and uploaded_by is distinct from :userId
                on conflict do nothing
                """, params(actor).addValue("id", mediaId));
    }

    /** For {@link ChatModerationService}, which does its own access checks: {@code tail} filters {@code chat_conversations c}. */
    List<ConversationView> conversationsWhere(ChatActor actor, String tail, Map<String, ?> values) {
        return views(actor, namedJdbc.query(CONVERSATION_SELECT + tail, params(actor).addValues(values),
                this::mapConversation));
    }

    /** Same, for messages: {@code tail} continues the {@code where} on {@code chat_messages m}. No access check. */
    List<MessageView> messagesWhere(ChatActor actor, String tail, Map<String, ?> values) {
        return namedJdbc.query(MESSAGE_SELECT + tail, params(actor).addValues(values), this::mapMessage);
    }

    static OffsetDateTime parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try {
            return Instant.parse(cursor).atOffset(ZoneOffset.UTC);
        } catch (DateTimeParseException invalid) {
            throw new BadRequestException("cursor is invalid.");
        }
    }

    /** One answer for unknown, foreign, ungranted, unfinished and non-image ids, so ids cannot be probed. */
    private void requireOwnImages(ChatActor actor, List<String> ids) {
        if (ids.isEmpty()) return;
        Integer usable = namedJdbc.queryForObject("""
                select count(*) from media_assets a where a.tenant_id = :tenantId and a.id in (:ids)
                  and a.status = 'committed' and a.mime_type like 'image/%'
                  and (a.uploaded_by = :userId or exists (select 1 from chat_media_grants g
                        where g.tenant_id = a.tenant_id and g.media_asset_id = a.id and g.user_id = :userId))
                """, params(actor).addValue("ids", ids), Integer.class);
        if (usable != ids.size()) throw new BadRequestException("attachmentIds is invalid.");
    }

    private MessageView append(ChatActor actor, String conversationId, Draft draft) {
        String id = IdGenerator.newId();
        OffsetDateTime now = OffsetDateTime.now();
        jdbc.update("""
                insert into chat_messages (tenant_id, id, conversation_id, sender_id, body, attachment_ids, link,
                                           idempotency_key, created_at)
                values (?, ?, ?, ?, ?, cast(? as jsonb), cast(? as jsonb), ?, ?)
                """, actor.tenantId(), id, conversationId, actor.userId(), draft.body(), draft.attachmentsJson(),
                draft.linkJson(), draft.key(), now);
        jdbc.update("update chat_conversations set last_message_at = ? where tenant_id = ? and id = ?",
                now, actor.tenantId(), conversationId);
        MessageView message = message(actor, id);
        List<String> recipients = jdbc.queryForList("select user_id from chat_participants"
                + " where tenant_id = ? and conversation_id = ? and user_id <> ? order by user_id",
                String.class, actor.tenantId(), conversationId, actor.userId());
        events.publishEvent(new ChatMessageSent(actor.tenantId(), conversationId, message, recipients));
        return message;
    }

    private ConversationView conversation(ChatActor actor, String conversationId) {
        return views(actor, List.of(requireVisible(actor, conversationId))).getFirst();
    }

    /** One query per kind of data for the whole page, not per conversation. */
    private List<ConversationView> views(ChatActor actor, List<ConversationRow> rows) {
        if (rows.isEmpty()) return List.of();
        MapSqlParameterSource byId = params(actor).addValue("ids", rows.stream().map(ConversationRow::id).toList());
        Map<String, List<ParticipantView>> participants = new HashMap<>();
        namedJdbc.query("""
                select p.conversation_id, p.user_id, coalesce(u.full_name, '') display_name, p.role, p.last_read_message_id,
                  k.class_label, k.school_name
                from chat_participants p left join users u on u.tenant_id = p.tenant_id and u.id = p.user_id
                left join lateral (select c.name class_label, e.name school_name from lms_students s
                  join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                  left join education_units e on e.tenant_id = c.tenant_id and e.id = c.school_id
                  where s.tenant_id = p.tenant_id and s.auth_user_id = p.user_id order by s.id limit 1) k
                  on p.role = 'STUDENT'
                where p.tenant_id = :tenantId and p.conversation_id in (:ids) order by p.user_id
                """, byId, rs -> {
            participants.computeIfAbsent(rs.getString("conversation_id"), key -> new ArrayList<>())
                    .add(new ParticipantView(rs.getString("user_id"), rs.getString("display_name"), rs.getString("role"),
                            rs.getString("last_read_message_id"), rs.getString("class_label"), rs.getString("school_name")));
        });
        // The newest id of each conversation first, then only those messages with their pictures and reactions.
        Map<String, MessageView> last = namedJdbc.query(MESSAGE_SELECT + """
                 and m.id in (select newest.id from chat_conversations c cross join lateral (select n.id from chat_messages n
                   where n.tenant_id = c.tenant_id and n.conversation_id = c.id order by n.created_at desc, n.id desc limit 1) newest
                   where c.tenant_id = :tenantId and c.id in (:ids))
                """, byId, this::mapMessage)
                .stream().collect(Collectors.toMap(MessageView::conversationId, Function.identity()));
        Map<String, Integer> unread = new HashMap<>();
        namedJdbc.query("select m.conversation_id, count(*) " + UNREAD + " and p.conversation_id in (:ids) group by m.conversation_id", byId,
                rs -> { unread.put(rs.getString(1), rs.getInt(2)); });
        Set<String> writable = rows.stream().noneMatch(row -> DIRECT.equals(row.kind())) ? Set.of()
                : policy.messageable(actor.tenantId(), actor.userId()).stream().map(ChatContact::userId)
                        .collect(Collectors.toSet());
        Set<String> locked = policy.lockedConversations(actor.tenantId(), actor.userId(),
                rows.stream().map(ConversationRow::id).toList());
        return rows.stream().map(row -> {
            List<ParticipantView> people = participants.getOrDefault(row.id(), List.of());
            boolean direct = DIRECT.equals(row.kind());
            String titleUser = direct ? otherUserId(actor, people.stream().map(ParticipantView::userId).toList())
                    : row.createdBy();
            boolean named = GROUP.equals(row.kind()) || ROOM.equals(row.kind());
            String title = named ? Objects.toString(row.title(), "") : !direct && actor.userId().equals(row.createdBy()) ? "Hỗ trợ IT"
                    : people.stream().filter(p -> p.userId().equals(titleUser)).map(ParticipantView::displayName)
                            .findFirst().orElse("");
            return new ConversationView(row.id(), row.kind(), title, people, last.get(row.id()),
                    unread.getOrDefault(row.id(), 0), row.supportStatus(), row.assigneeUserId(),
                    locked.contains(row.id()) || direct && !writable.contains(titleUser), row.lastMessageAt(),
                    GROUP.equals(row.kind()) ? row.createdBy() : null, locked.contains(row.id()));
        }).toList();
    }

    private ConversationRow requireVisible(ChatActor actor, String conversationId) {
        List<ConversationRow> rows = namedJdbc.query(CONVERSATION_SELECT + """
                where c.tenant_id = :tenantId and c.id = :id and ((c.kind = 'SUPPORT' and :staff) or exists (
                    select 1 from chat_participants p
                    where p.tenant_id = c.tenant_id and p.conversation_id = c.id and p.user_id = :userId
                      and (p.role <> 'STAFF' or :staff)))
                  and not """ + STUDENTS_ONLY, params(actor).addValue("id", conversationId),
                this::mapConversation);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Conversation was not found.");
        return rows.getFirst();
    }

    /**
     * A DIRECT turns read-only once the pair may no longer message each other (class change, teacher left, archive);
     * a chat between students is always closed to them, and a locked class closes their room and groups too.
     */
    private void requireWritable(ChatActor actor, ConversationRow row) {
        if (!policy.lockedConversations(actor.tenantId(), actor.userId(), List.of(row.id())).isEmpty()) {
            throw new ForbiddenException("CHAT_LOCKED");
        }
        if (!DIRECT.equals(row.kind())) return;
        List<String> people = jdbc.queryForList("select user_id from chat_participants"
                + " where tenant_id = ? and conversation_id = ?", String.class, actor.tenantId(), row.id());
        if (!policy.canDirect(actor.tenantId(), actor.userId(), otherUserId(actor, people))) {
            throw new ForbiddenException("CHAT_READ_ONLY");
        }
    }

    private static String otherUserId(ChatActor actor, List<String> userIds) {
        return userIds.stream().filter(id -> !id.equals(actor.userId())).findFirst().orElse("");
    }

    private ChatContact contact(String tenantId, String userId, String otherUserId) {
        return policy.messageable(tenantId, userId).stream().filter(c -> c.userId().equals(otherUserId)).findFirst()
                .orElse(null);
    }

    /** Serialises one user's writes until commit, so retries cannot duplicate and parallel sends cannot beat the limit. */
    private void lockSender(ChatActor actor) {
        jdbc.queryForList("select 1 from (select pg_advisory_xact_lock(hashtextextended(?, 0))) t",
                "chat:" + actor.tenantId() + ":" + actor.userId());
    }

    private void requireWithinRate(ChatActor actor) {
        Integer recent = jdbc.queryForObject("select count(*) from chat_messages"
                + " where tenant_id = ? and sender_id = ? and created_at > ?", Integer.class,
                actor.tenantId(), actor.userId(), OffsetDateTime.now().minusSeconds(60));
        if (recent >= MESSAGES_PER_MINUTE) throw new BadRequestException("CHAT_RATE_LIMITED");
    }

    private MessageView sentWithKey(ChatActor actor, String key) {
        return namedJdbc.query(MESSAGE_SELECT + " and m.sender_id = :userId and m.idempotency_key = :key",
                params(actor).addValue("key", key), this::mapMessage).stream().findFirst().orElse(null);
    }

    private MessageView message(ChatActor actor, String messageId) {
        return namedJdbc.query(MESSAGE_SELECT + " and m.id = :id", params(actor).addValue("id", messageId),
                this::mapMessage).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Message was not found."));
    }

    private Draft draft(String body, List<String> attachmentIds, JsonNode link, String idempotencyKey) {
        String text = body == null ? "" : body.strip();
        List<String> attachments = attachmentIds == null ? List.of() : attachmentIds.stream().distinct().toList();
        if (text.isEmpty() && attachments.isEmpty()) throw new BadRequestException("A message needs text or an image.");
        if (text.length() > MAX_BODY) throw new BadRequestException("body exceeds " + MAX_BODY + " characters.");
        if (attachments.size() > MAX_ATTACHMENTS) {
            throw new BadRequestException("At most " + MAX_ATTACHMENTS + " images per message.");
        }
        if (attachments.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 36)) {
            throw new BadRequestException("attachmentIds is invalid.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.strip().length() > 128) {
            throw new BadRequestException("idempotencyKey must be 1 to 128 characters.");
        }
        return new Draft(text, attachments, mapper.writeValueAsString(attachments), json(link, "link", 2000),
                idempotencyKey.strip());
    }

    /** Client JSON: an object of bounded size, or nothing. */
    private String json(JsonNode node, String field, int maxLength) {
        if (node == null || node.isNull()) return null;
        String value = mapper.writeValueAsString(node);
        if (!node.isObject() || value.length() > maxLength) throw new BadRequestException(field + " is invalid.");
        return value;
    }

    private static int pageSize(int limit) {
        return limit <= 0 ? 30 : Math.min(limit, 50);
    }

    private static MapSqlParameterSource params(ChatActor actor) {
        return new MapSqlParameterSource("tenantId", actor.tenantId()).addValue("userId", actor.userId())
                .addValue("staff", actor.supportStaff());
    }

    private ConversationRow mapConversation(ResultSet rs, int rowNumber) throws SQLException {
        return new ConversationRow(rs.getString("id"), rs.getString("kind"), rs.getString("support_status"),
                rs.getString("assignee_user_id"), rs.getString("created_by"),
                rs.getObject("last_message_at", OffsetDateTime.class).toInstant(), rs.getString("title"));
    }

    private MessageView mapMessage(ResultSet rs, int rowNumber) throws SQLException {
        String link = rs.getString("link");
        return new MessageView(rs.getString("id"), rs.getString("conversation_id"), rs.getString("sender_id"),
                rs.getString("body"), mapper.readValue(rs.getString("attachment_ids"), new TypeReference<List<String>>() { }),
                mapper.readValue(rs.getString("attachments"), new TypeReference<List<AttachmentView>>() { }),
                link == null ? null : mapper.readTree(link), rs.getInt("heart_count"), rs.getBoolean("hearted"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                mapper.readValue(rs.getString("reactions"), new TypeReference<List<ReactionView>>() { }),
                rs.getString("my_reaction"));
    }

    private record ConversationRow(String id, String kind, String supportStatus, String assigneeUserId, String createdBy,
            Instant lastMessageAt, String title) { }

    private record Draft(String body, List<String> attachmentIds, String attachmentsJson, String linkJson, String key) { }
}
