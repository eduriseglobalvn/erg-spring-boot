package com.erg.ergspringboot.elearning.web;

import com.erg.ergspringboot.elearning.ChatOperations;
import com.erg.ergspringboot.elearning.authorization.ElearningChatAccess;
import com.erg.ergspringboot.elearning.authorization.ElearningSupportQueueManage;
import com.erg.ergspringboot.elearning.internal.chat.ChatContact;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.BannedWordsView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.PeerLockView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportDetail;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SanctionView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportMemberView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportStaffView;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Tin nhắn over GraphQL. {@code link} and {@code context} travel as JSON text. */
@Controller
public class ChatGraphQlController {

    /** Phòng đào tạo and Quản trị; not Vận hành, who only read. */
    private static final String[] LOCK_ADMIN = {"elearning.manage", "*"};

    private final ChatOperations chat;
    private final GraphQlAccessSupport accessSupport;
    private final ObjectMapper mapper;

    public ChatGraphQlController(ChatOperations chat, GraphQlAccessSupport accessSupport, ObjectMapper mapper) {
        this.chat = chat;
        this.accessSupport = accessSupport;
        this.mapper = mapper;
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatConversations")
    @ElearningChatAccess
    public List<ConversationView> chatConversations(@Argument String tenantId, @Argument String kind,
                                                    @Argument String cursor) {
        return chat.list(actor(tenantId), kind, cursor, 0);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatMessages")
    @ElearningChatAccess
    public List<MessageView> chatMessages(@Argument String tenantId, @Argument String conversationId,
                                          @Argument String before, @Argument Integer limit) {
        return chat.messages(actor(tenantId), conversationId, before, limit == null ? 0 : limit);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatContacts")
    @ElearningChatAccess
    public List<ChatContact> chatContacts(@Argument String tenantId) {
        return chat.contacts(actor(tenantId));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatUnreadCount")
    @ElearningChatAccess
    public int chatUnreadCount(@Argument String tenantId) {
        return chat.unreadCount(actor(tenantId));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatSupportQueue")
    @ElearningSupportQueueManage
    public List<ConversationView> chatSupportQueue(@Argument String tenantId, @Argument String status,
                                                   @Argument String assigneeUserId, @Argument String cursor) {
        return chat.supportQueue(actor(tenantId), status, assigneeUserId, cursor);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatSupportContext")
    @ElearningSupportQueueManage
    public String chatSupportContext(@Argument String tenantId, @Argument String conversationId) {
        return chat.supportContext(actor(tenantId), conversationId);
    }

    /** Open to every chat user: the «IT» group of the contact rail. */
    @SchemaMapping(typeName = "ElearningQuery", field = "chatSupportStaff")
    @ElearningChatAccess
    public List<SupportStaffView> chatSupportStaff(@Argument String tenantId) {
        return chat.supportStaff(actor(tenantId));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatSupportMembers")
    @ElearningSupportQueueManage
    public List<SupportMemberView> chatSupportMembers(@Argument String tenantId) {
        accessSupport.assertPermission(accessSupport.currentPrincipal(), LOCK_ADMIN);
        return chat.supportMembers(actor(tenantId));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatMyPresenceHidden")
    @ElearningChatAccess
    public boolean chatMyPresenceHidden(@Argument String tenantId) {
        return chat.presenceHidden(actor(tenantId));
    }

    /** {@code admin}: the tenant-wide view, for those who manage e-learning; otherwise the classes the caller teaches.
     *  {@code schoolId}: every open class of that school instead. */
    @SchemaMapping(typeName = "ElearningQuery", field = "chatPeerLocks")
    @ElearningChatAccess
    public List<PeerLockView> chatPeerLocks(@Argument String tenantId, @Argument Boolean admin, @Argument String schoolId) {
        boolean wide = Boolean.TRUE.equals(admin) || schoolId != null;
        if (wide) requireLockAdmin();
        if (schoolId != null) return chat.peerLocksOfSchool(actor(tenantId), schoolId);
        return chat.peerLocks(actor(tenantId), wide);
    }

    /** The module narrows reports to support staff and the homeroom teacher. */
    @SchemaMapping(typeName = "ElearningQuery", field = "chatReports")
    @ElearningChatAccess
    public List<ReportView> chatReports(@Argument String tenantId, @Argument Boolean unresolvedOnly) {
        return chat.reports(actor(tenantId), !Boolean.FALSE.equals(unresolvedOnly));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatReport")
    @ElearningChatAccess
    public ReportDetail chatReport(@Argument String tenantId, @Argument String reportId) {
        return chat.reportDetail(actor(tenantId), reportId);
    }

    @MutationMapping
    @ElearningChatAccess
    public ConversationView chatOpenDirect(@Argument ChatOpenDirectInput input) {
        return chat.openDirect(actor(input.tenantId()), input.userId());
    }

    @MutationMapping
    @ElearningChatAccess
    public ConversationView chatCreateSupport(@Argument ChatCreateSupportInput input) {
        return chat.createSupport(actor(input.tenantId()), input.body(), input.attachmentIds(),
                json(input.context(), "context"), input.idempotencyKey());
    }

    @MutationMapping
    @ElearningChatAccess
    public MessageView chatSend(@Argument ChatSendInput input) {
        return chat.send(actor(input.tenantId()), input.conversationId(), input.body(), input.attachmentIds(),
                json(input.link(), "link"), input.idempotencyKey());
    }

    @MutationMapping
    @ElearningChatAccess
    public boolean chatMarkRead(@Argument ChatMarkReadInput input) {
        chat.markRead(actor(input.tenantId()), input.conversationId(), input.messageId());
        return true;
    }

    @MutationMapping
    @ElearningChatAccess
    public MessageView chatSetHeart(@Argument ChatSetHeartInput input) {
        return chat.setHeart(actor(input.tenantId()), input.messageId(), input.on());
    }

    @MutationMapping
    @ElearningChatAccess
    public MessageView chatReact(@Argument ChatReactInput input) {
        return chat.react(actor(input.tenantId()), input.messageId(), input.emoji());
    }

    @MutationMapping
    @ElearningChatAccess
    public ConversationView chatCreateGroup(@Argument ChatCreateGroupInput input) {
        return chat.createGroup(actor(input.tenantId()), input.title(), input.memberIds());
    }

    /** Null when the caller left the group. */
    @MutationMapping
    @ElearningChatAccess
    public ConversationView chatUpdateGroup(@Argument ChatUpdateGroupInput input) {
        return chat.updateGroup(actor(input.tenantId()), input.conversationId(), input.title(), input.addUserIds(),
                input.removeUserIds());
    }

    @MutationMapping
    @ElearningChatAccess
    public boolean chatReport(@Argument ChatReportInput input) {
        chat.report(actor(input.tenantId()), input.messageId(), input.reason());
        return true;
    }

    @MutationMapping
    @ElearningSupportQueueManage
    public ConversationView chatUpdateSupport(@Argument ChatUpdateSupportInput input) {
        return chat.updateSupport(actor(input.tenantId()), input.conversationId(), input.status(),
                input.assigneeUserId());
    }

    @MutationMapping
    @ElearningChatAccess
    public boolean chatResolveReport(@Argument ChatResolveReportInput input) {
        chat.resolveReport(actor(input.tenantId()), input.reportId());
        return true;
    }

    /** Support staff see every sanction, a homeroom teacher those of their class; the module refuses everyone else. */
    @SchemaMapping(typeName = "ElearningQuery", field = "chatSanctions")
    @ElearningChatAccess
    public List<SanctionView> chatSanctions(@Argument String tenantId, @Argument Boolean activeOnly) {
        return chat.sanctions(actor(tenantId), Boolean.TRUE.equals(activeOnly));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "chatBannedWords")
    @ElearningChatAccess
    public BannedWordsView chatBannedWords(@Argument String tenantId) {
        requireLockAdmin();
        return chat.bannedWords(actor(tenantId));
    }

    @MutationMapping
    @ElearningChatAccess
    public boolean chatHandleReport(@Argument ChatHandleReportInput input) {
        chat.handleReport(actor(input.tenantId()), input.reportId(), input.action(), input.days(), input.note());
        return true;
    }

    @MutationMapping
    @ElearningChatAccess
    public boolean chatLiftLock(@Argument ChatLiftLockInput input) {
        chat.liftLock(actor(input.tenantId()), input.sanctionId());
        return true;
    }

    @MutationMapping
    @ElearningChatAccess
    public BannedWordsView chatUpdateBannedWords(@Argument ChatUpdateBannedWordsInput input) {
        requireLockAdmin();
        ChatActor admin = actor(input.tenantId());
        if (input.add() != null) chat.addBannedWords(admin, input.add());
        if (input.remove() != null) chat.removeBannedWord(admin, input.remove());
        if (input.mode() != null) chat.setBannedWordMode(admin, input.mode());
        return chat.bannedWords(admin);
    }

    @MutationMapping
    @ElearningChatAccess
    public boolean chatSetPresenceHidden(@Argument ChatSetPresenceHiddenInput input) {
        chat.setPresenceHidden(actor(input.tenantId()), input.hidden());
        return true;
    }

    @MutationMapping
    @ElearningSupportQueueManage
    public boolean chatSetSupportMember(@Argument ChatSetSupportMemberInput input) {
        accessSupport.assertPermission(accessSupport.currentPrincipal(), LOCK_ADMIN);
        chat.setSupportMember(actor(input.tenantId()), input.userId(), input.listed());
        return true;
    }

    /** A teacher for a class they teach; the wider scopes need {@link #LOCK_ADMIN}. */
    @MutationMapping
    @ElearningChatAccess
    public boolean chatSetPeerLock(@Argument ChatSetPeerLockInput input) {
        chat.setPeerLock(actor(input.tenantId()), accessSupport.isAllowed(accessSupport.currentPrincipal(), LOCK_ADMIN),
                input.scope(), input.scopeId(), input.locked());
        return true;
    }

    private ChatActor actor(String requestedTenantId) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "elearning.discussion.write_self", "elearning.discussion.moderate",
                "support.ticket.manage", "*");
        return new ChatActor(accessSupport.verifiedTenantId(principal, requestedTenantId), principal.userId(),
                accessSupport.isAllowed(principal, "support.ticket.manage", "*"),
                accessSupport.isAllowed(principal, LOCK_ADMIN));
    }

    private void requireLockAdmin() {
        accessSupport.assertPermission(accessSupport.currentPrincipal(), LOCK_ADMIN);
    }

    /** Size and shape are checked by the module. */
    private JsonNode json(String text, String field) {
        if (text == null) return null;
        try {
            return mapper.readTree(text);
        } catch (JacksonException invalid) {
            throw new BadRequestException(field + " is invalid.");
        }
    }

    public record ChatOpenDirectInput(String tenantId, String userId) { }

    public record ChatCreateSupportInput(String tenantId, String body, List<String> attachmentIds, String context,
                                         String idempotencyKey) { }

    public record ChatSendInput(String tenantId, String conversationId, String body, List<String> attachmentIds,
                                String link, String idempotencyKey) { }

    public record ChatMarkReadInput(String tenantId, String conversationId, String messageId) { }

    public record ChatSetHeartInput(String tenantId, String messageId, boolean on) { }

    public record ChatReactInput(String tenantId, String messageId, String emoji) { }

    public record ChatCreateGroupInput(String tenantId, String title, List<String> memberIds) { }

    public record ChatUpdateGroupInput(String tenantId, String conversationId, String title, List<String> addUserIds,
            List<String> removeUserIds) { }

    public record ChatReportInput(String tenantId, String messageId, String reason) { }

    public record ChatUpdateSupportInput(String tenantId, String conversationId, String status, String assigneeUserId) { }

    public record ChatResolveReportInput(String tenantId, String reportId) { }

    public record ChatSetPresenceHiddenInput(String tenantId, boolean hidden) { }

    public record ChatSetSupportMemberInput(String tenantId, String userId, boolean listed) { }

    public record ChatHandleReportInput(String tenantId, String reportId, String action, Integer days, String note) { }

    public record ChatLiftLockInput(String tenantId, String sanctionId) { }

    public record ChatUpdateBannedWordsInput(String tenantId, List<String> add, String remove, String mode) { }

    public record ChatSetPeerLockInput(String tenantId, String scope, String scopeId, boolean locked) { }
}
