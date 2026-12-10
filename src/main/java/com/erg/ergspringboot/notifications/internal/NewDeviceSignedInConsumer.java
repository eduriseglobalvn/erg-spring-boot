package com.erg.ergspringboot.notifications.internal;

import com.erg.ergspringboot.auth.NewDeviceSignedIn;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;

/** Tells a teacher or admin that their account was just signed in on a new device. */
@Component
public class NewDeviceSignedInConsumer {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final NotificationCommandService commands;

    public NewDeviceSignedInConsumer(NotificationCommandService commands) {
        this.commands = commands;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(NewDeviceSignedIn event) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(event.tenantId(), null, "system"))) {
            String body = "Tài khoản của bạn vừa đăng nhập trên " + event.deviceName() + " lúc "
                    + TIME.format(event.occurredAt())
                    + ". Nếu không phải bạn, hãy vào Hồ sơ > Bảo mật để đăng xuất thiết bị đó và đổi mật khẩu.";
            commands.enqueue(new NotificationCommand(event.tenantId(), event.userId(), event.eventId(),
                    "NEW_DEVICE_SIGN_IN", "auth_session", event.userId(), "Đăng nhập trên thiết bị mới", body,
                    null, "normal", "lms", List.of(event.userId()), null,
                    Map.of("deviceName", event.deviceName())));
        }
    }
}
