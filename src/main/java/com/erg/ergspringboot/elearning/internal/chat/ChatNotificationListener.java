package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/** Push notices for chat participants who have no inbox open (hidden presence still counts as online). */
@Component
public class ChatNotificationListener {

    private static final long QUIET_MS = 5 * 60_000;
    private static final int PREVIEW_MAX = 140;

    private record Pair(String conversationId, String userId) { }

    private record Recipient(String userId, String role) { }

    // shortcut: throttle chỉ sống trong 1 JVM (như ChatPresenceRegistry), nhiều instance backend thì chuyển sang Redis.
    private final Map<Pair, Long> notifiedAt = new ConcurrentHashMap<>();
    private final JdbcTemplate jdbc;
    private final ChatPresenceRegistry presence;
    private final UserRepository users;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate writes;
    private final Clock clock;

    @Autowired // two constructors: Spring needs to be told which one
    public ChatNotificationListener(JdbcTemplate jdbc, ChatPresenceRegistry presence, UserRepository users,
            ApplicationEventPublisher events,
            @Qualifier("postgresTransactionManager") PlatformTransactionManager transactions) {
        this(jdbc, presence, users, events, transactions, Clock.systemUTC());
    }

    ChatNotificationListener(JdbcTemplate jdbc, ChatPresenceRegistry presence, UserRepository users,
            ApplicationEventPublisher events, PlatformTransactionManager transactions, Clock clock) {
        this.jdbc = jdbc;
        this.presence = presence;
        this.users = users;
        this.events = events;
        // The notice consumer is itself an after-commit listener: published outside a new transaction it is dropped.
        this.writes = new TransactionTemplate(transactions);
        this.writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void messageSent(ChatMessageSent event) {
        String sender = event.message().senderId();
        inTenant(event.tenantId(), () -> {
            String name = jdbc.queryForObject("select coalesce(max(full_name), '') from users"
                    + " where tenant_id = ? and id = ?", String.class, event.tenantId(), sender);
            String preview = event.message().body().isBlank() ? "Đã gửi ảnh" : preview(event.message().body());
            long now = clock.millis();
            notifiedAt.values().removeIf(at -> now - at >= QUIET_MS);
            List<Recipient> participants = recipients(event.tenantId(), event.conversationId());
            List<Recipient> audience = new ArrayList<>(participants.stream()
                    .filter(r -> event.recipientUserIds().contains(r.userId())).toList());
            if (participants.stream().noneMatch(r -> "STAFF".equals(r.role()))
                    && isSupportTicket(event.tenantId(), event.conversationId())) {
                // No supporter has picked the ticket up yet: everyone who could should hear of it.
                supportStaff(event.tenantId()).forEach(id -> audience.add(new Recipient(id, "STAFF")));
            }
            for (Recipient to : audience) {
                if (to.userId().equals(sender)
                        || presence.isOnline(event.tenantId(), to.userId())
                        // A STAFF row outlives the permission: a revoked supporter must not get previews.
                        || "STAFF".equals(to.role()) && !supportStaff(event.tenantId()).contains(to.userId())
                        || notifiedAt.putIfAbsent(new Pair(event.conversationId(), to.userId()), now) != null) {
                    continue;
                }
                publish(event.tenantId(), "CHAT_MESSAGE", event.conversationId(), name, preview, sender, to);
            }
        });
    }

    /** Never throttled. Reopening a ticket is silent. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void supportStatusChanged(ChatSupportStatusChanged event) {
        String label = switch (event.status()) {
            case "IN_PROGRESS" -> "Đang xử lý";
            case "DONE" -> "Đã xong";
            default -> null;
        };
        String to = event.requesterUserId();
        if (label == null || to.equals(event.actorUserId()) || presence.isOnline(event.tenantId(), to)) return;
        inTenant(event.tenantId(), () -> {
            String first = jdbc.queryForObject("select coalesce((select body from chat_messages where tenant_id = ?"
                    + " and conversation_id = ? order by created_at, id limit 1), '')",
                    String.class, event.tenantId(), event.conversationId());
            recipients(event.tenantId(), event.conversationId()).stream().filter(r -> r.userId().equals(to))
                    .forEach(r -> publish(event.tenantId(), "CHAT_SUPPORT_STATUS", event.conversationId(),
                            "Báo lỗi: " + label, preview(first), event.actorUserId(), r));
        });
    }

    private void inTenant(String tenantId, Runnable work) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, "", "elearning"))) {
            writes.executeWithoutResult(status -> work.run());
        }
    }

    private List<Recipient> recipients(String tenantId, String conversationId) {
        return jdbc.query("select user_id, role from chat_participants where tenant_id = ? and conversation_id = ?"
                + " order by user_id", (rs, row) -> new Recipient(rs.getString(1), rs.getString(2)),
                tenantId, conversationId);
    }

    private boolean isSupportTicket(String tenantId, String conversationId) {
        return !jdbc.queryForList("select 1 from chat_conversations where tenant_id = ? and id = ? and kind = 'SUPPORT'",
                tenantId, conversationId).isEmpty();
    }

    private Set<String> supportStaff(String tenantId) {
        Set<String> staff = new TreeSet<>(users.findActiveUserIdsHoldingPermission(tenantId,
                ChatRealtimeChannel.SUPPORT_PERMISSION, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))));
        // The super admins hold "*", which the permission lookup does not expand.
        staff.addAll(users.findActiveUserIdsHoldingRole(tenantId, "system.super_admin"));
        return staff;
    }

    private void publish(String tenantId, String type, String conversationId, String title, String preview,
            String actorId, Recipient to) {
        String portal;
        String url;
        switch (to.role()) {
            case "STUDENT" -> {
                portal = "elearning";
                url = "/student?tab=messages&conversation=";
            }
            case "STAFF" -> {
                portal = "lcms";
                url = "/admin/support?conversation=";
            }
            default -> {
                portal = "lms";
                url = "/teacher/messages?conversation=";
            }
        }
        events.publishEvent(new ElearningNotice("chat:" + IdGenerator.newId(), tenantId, type, "chat_conversation",
                conversationId, title, preview, actorId, List.of(to.userId()), portal, url + conversationId));
    }

    /** At most {@value #PREVIEW_MAX} chars, never cutting a surrogate pair (emoji) in half. */
    private static String preview(String body) {
        if (body.length() <= PREVIEW_MAX) return body;
        int end = Character.isHighSurrogate(body.charAt(PREVIEW_MAX - 1)) ? PREVIEW_MAX - 1 : PREVIEW_MAX;
        return body.substring(0, end);
    }
}
