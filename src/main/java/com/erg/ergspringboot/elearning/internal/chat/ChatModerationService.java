package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportDetail;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportPersonView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportMemberView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportStaffView;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The support queue (support staff only) and reported messages. A report is the one way into a private conversation:
 * support staff see every report; the current homeroom teacher of the people in it sees it too, unless they are one of
 * them. Everyone else is refused.
 */
@Service
public class ChatModerationService {

    private static final Set<String> STATUSES = Set.of("OPEN", "IN_PROGRESS", "DONE");

    private static final String REPORT_SELECT = """
            select r.id, r.reason, r.reporter_id, r.created_at, r.resolved_by, r.resolved_at, r.message_id,
                   m.conversation_id, c.kind, c.created_by
            from chat_message_reports r
            join chat_messages m on m.tenant_id = r.tenant_id and m.id = r.message_id
            join chat_conversations c on c.tenant_id = m.tenant_id and c.id = m.conversation_id
            where r.tenant_id = :tenantId
            """;

    /** Narrows a homeroom teacher's list in SQL; {@link #maySee} decides. */
    private static final String ABOUT_MY_CLASS = """
             and ((c.kind in ('GROUP', 'ROOM') and exists (select 1 from academic_classes a
               where a.tenant_id = c.tenant_id and a.id = c.academic_class_id and a.homeroom_teacher_id = :userId))
             or (exists (select 1 from chat_participants p
               join lms_students s on s.tenant_id = p.tenant_id and s.auth_user_id = p.user_id
               join academic_classes a on a.tenant_id = s.tenant_id and a.id = s.academic_class_id
               where p.tenant_id = c.tenant_id and p.conversation_id = c.id and a.homeroom_teacher_id = :userId)
             and not exists (select 1 from chat_participants p
               where p.tenant_id = c.tenant_id and p.conversation_id = c.id and p.user_id = :userId)))
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ChatService chat;
    private final ChatAccessPolicy policy;
    private final LmsStudentIdentityLookup identities;
    private final UserRepository users;
    private final ApplicationEventPublisher events;
    private final ChatSanctions sanctions;

    public ChatModerationService(JdbcTemplate jdbc, ChatService chat, ChatAccessPolicy policy,
            LmsStudentIdentityLookup identities,
            UserRepository users, ApplicationEventPublisher events, ChatSanctions sanctions) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.chat = chat;
        this.policy = policy;
        this.identities = identities;
        this.users = users;
        this.events = events;
        this.sanctions = sanctions;
    }

    /** Newest first, 30 a page. {@code cursor} is the previous page's last {@code lastMessageAt}. */
    @Transactional(readOnly = true)
    public List<ConversationView> supportQueue(ChatActor staff, String status, String assigneeUserId, String cursor) {
        requireStaff(staff);
        Map<String, Object> values = new HashMap<>();
        values.put("status", status(status));
        values.put("assignee", assigneeUserId == null || assigneeUserId.isBlank() ? null : assigneeUserId);
        values.put("before", ChatService.parseCursor(cursor));
        return chat.conversationsWhere(staff, """
                where c.tenant_id = :tenantId and c.kind = 'SUPPORT'
                  and (cast(:status as varchar) is null or c.support_status = :status)
                  and (cast(:assignee as varchar) is null or c.assignee_user_id = :assignee)
                  and (cast(:before as timestamptz) is null or c.last_message_at < :before)
                order by c.last_message_at desc, c.id desc limit 30
                """, values);
    }

    /** A null argument leaves that field alone; a blank {@code assigneeUserId} unassigns. */
    @Transactional
    public ConversationView updateSupport(ChatActor staff, String conversationId, String status, String assigneeUserId) {
        requireStaff(staff);
        String tenantId = staff.tenantId();
        String wanted = status(status);
        Ticket ticket = jdbc.query("select support_status, created_by from chat_conversations"
                        + " where tenant_id = ? and id = ? and kind = 'SUPPORT' for update",
                        (rs, row) -> new Ticket(rs.getString(1), rs.getString(2)), tenantId, conversationId)
                .stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Conversation was not found."));
        if (assigneeUserId != null) {
            String assignee = assigneeUserId.isBlank() ? null : assigneeUserId;
            if (assignee != null && !listedSupportStaffIds(jdbc, users, tenantId).contains(assignee)) {
                throw new BadRequestException("assigneeUserId is invalid.");
            }
            jdbc.update("update chat_conversations set assignee_user_id = ? where tenant_id = ? and id = ?",
                    assignee, tenantId, conversationId);
        }
        if (wanted != null && !Objects.equals(wanted, ticket.status())) {
            jdbc.update("update chat_conversations set support_status = ? where tenant_id = ? and id = ?",
                    wanted, tenantId, conversationId);
            events.publishEvent(new ChatSupportStatusChanged(tenantId, conversationId, wanted, ticket.requester(),
                    staff.userId()));
        }
        return chat.conversationsWhere(staff, "where c.tenant_id = :tenantId and c.id = :id",
                Map.of("id", conversationId)).getFirst();
    }

    /** The device information of a ticket as JSON text, or null when none was sent. */
    @Transactional(readOnly = true)
    public String supportContext(ChatActor staff, String conversationId) {
        requireStaff(staff);
        List<String> found = jdbc.query("select support_context::text from chat_conversations"
                        + " where tenant_id = ? and id = ? and kind = 'SUPPORT'",
                (rs, row) -> rs.getString(1), staff.tenantId(), conversationId);
        if (found.isEmpty()) throw new ResourceNotFoundException("Conversation was not found.");
        return found.getFirst();
    }

    /**
     * The tenant IT staff by name: who a ticket may be assigned to, and the «IT» group every chat user sees
     * beside their contacts. Names only, like the teachers a student already sees.
     */
    @Transactional(readOnly = true)
    public List<SupportStaffView> supportStaff(ChatActor staff) {
        Set<String> ids = listedSupportStaffIds(jdbc, users, staff.tenantId());
        if (ids.isEmpty()) return List.of();
        return namedJdbc.query("select id, coalesce(full_name, '') from users"
                        + " where tenant_id = :tenantId and id in (:ids) order by 2, 1",
                params(staff).addValue("ids", ids),
                (rs, row) -> new SupportStaffView(rs.getString(1), rs.getString(2)));
    }

    /** Everyone whose role lets them work the queue, and whether they are listed as «IT hỗ trợ». */
    @Transactional(readOnly = true)
    public List<SupportMemberView> supportMembers(ChatActor admin) {
        Set<String> ids = supportStaffIds(users, admin.tenantId());
        if (ids.isEmpty()) return List.of();
        Set<String> listed = listedSupportStaffIds(jdbc, users, admin.tenantId());
        return namedJdbc.query("select id, coalesce(full_name, '') from users"
                        + " where tenant_id = :tenantId and id in (:ids) order by 2, 1",
                params(admin).addValue("ids", ids),
                (rs, row) -> new SupportMemberView(rs.getString(1), rs.getString(2), listed.contains(rs.getString(1))));
    }

    /** Lists or unlists someone; their role and their old conversations stay as they are. Someone must remain listed. */
    @Transactional
    public void setSupportMember(ChatActor admin, String userId, boolean listed) {
        String tenantId = admin.tenantId();
        if (!supportStaffIds(users, tenantId).contains(userId)) throw new BadRequestException("userId is invalid.");
        // One change at a time per tenant, so two admins cannot unlist the last two people together.
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", rs -> { }, "chat-support-members:" + tenantId);
        if (!listed && listedSupportStaffIds(jdbc, users, tenantId).equals(Set.of(userId))) {
            throw new BadRequestException("At least one person must stay in IT support.");
        }
        jdbc.update("""
                insert into chat_user_settings (tenant_id, user_id, support_unlisted) values (?, ?, ?)
                on conflict (tenant_id, user_id) do update set support_unlisted = excluded.support_unlisted
                """, tenantId, userId, !listed);
    }

    /** Newest first. Refused for anyone who is neither support staff nor a homeroom teacher. */
    @Transactional(readOnly = true)
    public List<ReportView> reports(ChatActor actor, boolean unresolvedOnly) {
        if (!actor.supportStaff() && !policy.isHomeroomTeacher(actor.tenantId(), actor.userId())) {
            throw new ForbiddenException("You may not read reported messages.");
        }
        // shortcut: only the newest 100 and no cursor; page it once a tenant's report list outgrows that.
        List<ReportRow> rows = namedJdbc.query(REPORT_SELECT
                + (unresolvedOnly ? " and r.resolved_at is null" : "")
                + (actor.supportStaff() ? "" : ABOUT_MY_CLASS)
                + " order by r.created_at desc, r.id desc limit 100", params(actor), this::mapReport);
        Map<String, Boolean> allowed = new HashMap<>();
        return views(actor, rows.stream()
                .filter(row -> allowed.computeIfAbsent(row.conversationId(), id -> maySee(actor, row)))
                .toList());
    }

    @Transactional(readOnly = true)
    public ReportDetail reportDetail(ChatActor actor, String reportId) {
        ReportRow row = requireReport(actor, reportId);
        ReportView report = views(actor, List.of(row)).getFirst();
        Map<String, Object> at = Map.of("conversationId", row.conversationId(), "messageId", row.messageId());
        String around = """
                 and m.conversation_id = :conversationId and (m.created_at, m.id) %s
                   (select t.created_at, t.id from chat_messages t where t.tenant_id = :tenantId and t.id = :messageId)
                 order by m.created_at %s, m.id %2$s limit 10
                """;
        String sender = report.message().senderId();
        List<String> actions = sanctions.allowed(actor, sender);
        ChatSanctions.Step step = ChatSanctions.suggest(actions, report.offenceNo());
        List<MessageView> context = new ArrayList<>(
                chat.messagesWhere(actor, around.formatted("<", "desc"), at).reversed());
        context.add(report.message());
        context.addAll(chat.messagesWhere(actor, around.formatted(">", "asc"), at));
        List<ReportPersonView> people = List.copyOf(
                people(actor, context.stream().map(MessageView::senderId).toList()).values());
        return new ReportDetail(report, context, people, sanctions.reportsOf(actor.tenantId(), row.messageId()),
                sanctions.homeroomName(actor.tenantId(), sender), sanctions.historyOf(actor, sender), actions,
                step.action(), step.days());
    }

    /** Settles a report and every other open one about the same message; the action must be one of the report's own. */
    @Transactional
    public void handleReport(ChatActor actor, String reportId, String action, Integer days, String note) {
        ReportRow row = requireReport(actor, reportId);
        sanctions.apply(actor, row.messageId(), row.reason(), action, days, note);
    }

    /** Keeps the first resolver. */
    @Transactional
    public void resolveReport(ChatActor actor, String reportId) {
        requireReport(actor, reportId);
        jdbc.update("update chat_message_reports set resolved_by = ?, resolved_at = now()"
                + " where tenant_id = ? and id = ? and resolved_at is null", actor.userId(), actor.tenantId(), reportId);
    }

    private ReportRow requireReport(ChatActor actor, String reportId) {
        ReportRow row = namedJdbc.query(REPORT_SELECT + " and r.id = :id", params(actor).addValue("id", reportId),
                        this::mapReport).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Report was not found."));
        if (!maySee(actor, row)) throw new ForbiddenException("You may not read this report.");
        return row;
    }

    /**
     * The homeroom is that of the class the people are in NOW, not the one stored on the conversation: the requester's
     * class for a ticket, the class the pair still shares for a direct chat. No such class: support staff only.
     */
    private boolean maySee(ChatActor actor, ReportRow row) {
        if (actor.supportStaff()) return true;
        String tenantId = actor.tenantId();
        if ("GROUP".equals(row.kind()) || "ROOM".equals(row.kind())) {
            // A group or class room is not private: the homeroom teacher of its class moderates it, member or not.
            String roomClass = jdbc.queryForObject("select academic_class_id from chat_conversations"
                    + " where tenant_id = ? and id = ?", String.class, tenantId, row.conversationId());
            return roomClass != null && policy.homeroomTeacherIds(tenantId, roomClass).contains(actor.userId());
        }
        List<String> people = jdbc.queryForList("select user_id from chat_participants"
                + " where tenant_id = ? and conversation_id = ? order by user_id",
                String.class, tenantId, row.conversationId());
        if (people.contains(actor.userId())) return false;
        String classId = "SUPPORT".equals(row.kind())
                ? identities.byAuthUser(tenantId, row.createdBy()).academicClassId()
                : people.size() == 2 ? policy.sharedClassId(tenantId, people.get(0), people.get(1)).orElse(null) : null;
        return classId != null && policy.homeroomTeacherIds(tenantId, classId).contains(actor.userId());
    }

    private List<ReportView> views(ChatActor actor, List<ReportRow> rows) {
        if (rows.isEmpty()) return List.of();
        Map<String, MessageView> messages = chat.messagesWhere(actor, " and m.id in (:ids)",
                        Map.of("ids", rows.stream().map(ReportRow::messageId).toList()))
                .stream().collect(Collectors.toMap(MessageView::id, Function.identity()));
        Map<String, ReportPersonView> people = people(actor, rows.stream()
                .flatMap(row -> Stream.of(row.reporterId(), messages.get(row.messageId()).senderId())).toList());
        Map<String, Integer> offences = sanctions.offences(actor.tenantId(),
                messages.values().stream().map(MessageView::senderId).collect(Collectors.toSet()));
        return rows.stream().map(row -> {
            MessageView message = messages.get(row.messageId());
            return new ReportView(row.id(), row.reason(), row.reporterId(), row.createdAt(), row.resolvedBy(),
                    row.resolvedAt(), message, row.conversationId(), people.get(message.senderId()),
                    people.get(row.reporterId()),
                    row.resolvedAt() == null && offences.containsKey(message.senderId()) ? offences.get(message.senderId()) + 1 : null);
        }).toList();
    }

    /** By user id, one query for all of them. A deleted account is left out. */
    private Map<String, ReportPersonView> people(ChatActor actor, List<String> userIds) {
        Map<String, ReportPersonView> people = new LinkedHashMap<>();
        namedJdbc.query("""
                select u.id, coalesce(u.full_name, '') display_name, k.class_label, k.school_name
                from users u
                left join lateral (select c.name class_label, e.name school_name from lms_students s
                  join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                  left join education_units e on e.tenant_id = c.tenant_id and e.id = c.school_id
                  where s.tenant_id = u.tenant_id and s.auth_user_id = u.id order by s.id limit 1) k on true
                where u.tenant_id = :tenantId and u.id in (:ids) order by u.id
                """, params(actor).addValue("ids", Set.copyOf(userIds)), rs -> {
            people.put(rs.getString("id"), new ReportPersonView(rs.getString("id"), rs.getString("display_name"),
                    rs.getString("class_label"), rs.getString("school_name")));
        });
        return people;
    }

    /** Who should hear of a new message in this conversation as a queue item: all listed support staff while none of
     *  them has picked the ticket up (as ChatNotificationListener decides it), otherwise nobody. */
    Set<String> unclaimedTicketAudience(String tenantId, String conversationId) {
        boolean ticket = !jdbc.queryForList("select 1 from chat_conversations"
                + " where tenant_id = ? and id = ? and kind = 'SUPPORT'", tenantId, conversationId).isEmpty();
        if (!ticket) return Set.of();
        List<String> handlers = jdbc.queryForList("select user_id from chat_participants"
                + " where tenant_id = ? and conversation_id = ? and role = 'STAFF'", String.class, tenantId, conversationId);
        Set<String> listed = listedSupportStaffIds(jdbc, users, tenantId);
        return handlers.stream().anyMatch(listed::contains) ? Set.of() : listed;
    }

    /** Active users who may work the support queue. */
    static Set<String> supportStaffIds(UserRepository users, String tenantId) {
        Set<String> staff = new TreeSet<>(users.findActiveUserIdsHoldingPermission(tenantId,
                ChatRealtimeChannel.SUPPORT_PERMISSION, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))));
        // The super admins hold "*", which the permission lookup does not expand.
        staff.addAll(users.findActiveUserIdsHoldingRole(tenantId, "system.super_admin"));
        return staff;
    }

    /** {@link #supportStaffIds} without those an admin took off the «IT hỗ trợ» list. */
    static Set<String> listedSupportStaffIds(JdbcTemplate jdbc, UserRepository users, String tenantId) {
        Set<String> staff = supportStaffIds(users, tenantId);
        jdbc.queryForList("select user_id from chat_user_settings where tenant_id = ? and support_unlisted",
                String.class, tenantId).forEach(staff::remove);
        return staff;
    }

    private static void requireStaff(ChatActor actor) {
        if (!actor.supportStaff()) throw new ForbiddenException("Support staff only.");
    }

    private static String status(String status) {
        if (status == null || status.isBlank()) return null;
        String wanted = status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(wanted)) throw new BadRequestException("status must be OPEN, IN_PROGRESS or DONE.");
        return wanted;
    }

    private static MapSqlParameterSource params(ChatActor actor) {
        return new MapSqlParameterSource("tenantId", actor.tenantId()).addValue("userId", actor.userId());
    }

    private ReportRow mapReport(ResultSet rs, int rowNumber) throws SQLException {
        OffsetDateTime resolvedAt = rs.getObject("resolved_at", OffsetDateTime.class);
        return new ReportRow(rs.getString("id"), rs.getString("reason"), rs.getString("reporter_id"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getString("resolved_by"),
                resolvedAt == null ? null : resolvedAt.toInstant(), rs.getString("message_id"),
                rs.getString("conversation_id"), rs.getString("kind"), rs.getString("created_by"));
    }

    private record Ticket(String status, String requester) { }

    private record ReportRow(String id, String reason, String reporterId, Instant createdAt, String resolvedBy,
            Instant resolvedAt, String messageId, String conversationId, String kind, String createdBy) { }
}
