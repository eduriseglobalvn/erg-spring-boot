package com.erg.ergspringboot.notifications.internal;

import com.erg.ergspringboot.elearning.ElearningNotice;
import java.util.Map;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import com.erg.ergspringboot.platform.security.TenantContext;
import org.springframework.transaction.annotation.Propagation;

/** Turns student discussion replies, Hộp thư messages and support tickets into in-app notifications. */
@Component
public class ElearningNoticeConsumer {

    private final NotificationCommandService commands;

    public ElearningNoticeConsumer(NotificationCommandService commands) {
        this.commands = commands;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(ElearningNotice notice) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(notice.tenantId(), null, "system"))) {
            if (notice.recipientUserIds() == null || notice.recipientUserIds().isEmpty()) {
                return;
            }
            commands.enqueue(new NotificationCommand(notice.tenantId(), notice.actorId(), notice.eventId(), notice.eventType(),
                    notice.sourceType(), notice.sourceId(), notice.title(), notice.preview(), notice.actionUrl(), "normal",
                    // Events stored before the field existed have no portal.
                    notice.portal() == null ? "elearning" : notice.portal(), notice.recipientUserIds(), null, Map.of("sourceId", notice.sourceId())));
        }
    }
}
