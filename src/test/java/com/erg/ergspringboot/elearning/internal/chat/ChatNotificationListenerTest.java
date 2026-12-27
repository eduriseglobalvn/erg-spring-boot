package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.AttachmentView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Offline push notices. The captured notices went through an AFTER_COMMIT listener, as the real consumer does: a
 * notice published outside a transaction would never arrive.
 */
@Testcontainers(disabledWithoutDocker = true)
class ChatNotificationListenerTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_chat")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    static JdbcTemplate jdbc;
    static DataSourceTransactionManager transactions;

    @Configuration
    @EnableTransactionManagement
    static class Transactions { }

    static final class Notices {
        final List<ElearningNotice> all = new ArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void on(ElearningNotice notice) {
            all.add(notice);
        }
    }

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final UserRepository users = mock(UserRepository.class);
    private final Notices notices = new Notices();
    private ChatPresenceRegistry presence;
    private AnnotationConfigApplicationContext context;

    @BeforeAll
    static void seed() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK)
                .load()
                .migrate();
        DriverManagerDataSource source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new JdbcTemplate(source);
        transactions = new DataSourceTransactionManager(source);
        for (String id : new String[] {"a", "b", "it", "it2"}) {
            jdbc.update("insert into users (id, created_at, updated_at, tenant_id, full_name, email, status)"
                    + " values (?, now(), now(), 't', ?, ?, 'ACTIVE')", id, "Name " + id, id + "@x.test");
        }
        jdbc.update("insert into chat_conversations (tenant_id, id, kind, support_status, created_by)"
                + " values ('t', 'ticket', 'SUPPORT', 'OPEN', 'a')");
        jdbc.update("insert into chat_participants (tenant_id, conversation_id, user_id, role) values"
                + " ('t', 'ticket', 'a', 'STUDENT'), ('t', 'ticket', 'it', 'STAFF')");
        jdbc.update("insert into chat_conversations (tenant_id, id, kind, support_status, created_by)"
                + " values ('t', 'fresh', 'SUPPORT', 'OPEN', 'a')");
        jdbc.update("insert into chat_participants (tenant_id, conversation_id, user_id, role)"
                + " values ('t', 'fresh', 'a', 'STUDENT')");
    }

    @BeforeEach
    void start() {
        Clock clock = mock(Clock.class);
        when(clock.millis()).thenAnswer(call -> now.get());
        when(users.findActiveUserIdsHoldingPermission(anyString(), anyString(), any())).thenReturn(List.of("it"));
        presence = new ChatPresenceRegistry(jdbc, transactions);
        context = new AnnotationConfigApplicationContext();
        context.register(Transactions.class);
        context.registerBean("postgresTransactionManager", DataSourceTransactionManager.class, () -> transactions);
        context.registerBean(Notices.class, () -> notices);
        context.registerBean(ChatNotificationListener.class,
                () -> new ChatNotificationListener(jdbc, presence, users, context, transactions, clock));
        context.refresh();
    }

    @AfterEach
    void stop() {
        context.close();
    }

    private void commit(Object event) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> context.publishEvent(event));
    }

    private static ChatMessageSent message(String sender, String body, String... recipients) {
        List<AttachmentView> images = body.isEmpty()
                ? List.of(new AttachmentView("m", "u", 1, 1)) : List.of();
        MessageView view = new MessageView("m1", "ticket", sender, body, List.of(), images, null, 0, false, Instant.EPOCH);
        return new ChatMessageSent("t", "ticket", view, Arrays.asList(recipients));
    }

    @Test
    void offlineRecipientGetsNotice() {
        commit(message("it", "x".repeat(139) + "😀 tail", "a", "it"));

        assertThat(notices.all).singleElement().satisfies(n -> {
            assertThat(n.eventType()).isEqualTo("CHAT_MESSAGE");
            assertThat(n.sourceType()).isEqualTo("chat_conversation");
            assertThat(n.sourceId()).isEqualTo("ticket");
            assertThat(n.title()).isEqualTo("Name it");
            assertThat(n.preview()).isEqualTo("x".repeat(139));
            assertThat(n.actorId()).isEqualTo("it");
            assertThat(n.recipientUserIds()).containsExactly("a");
            assertThat(n.portal()).isEqualTo("elearning");
            assertThat(n.actionUrl()).isEqualTo("/student?tab=messages&conversation=ticket");
        });
    }

    @Test
    void onlineRecipientGetsNoNotice() {
        presence.join("t", "a");

        commit(message("it", "chào", "a"));
        commit(new ChatSupportStatusChanged("t", "ticket", "DONE", "a", "it"));

        assertThat(notices.all).isEmpty();
    }

    @Test
    void secondMessageWithinFiveMinutesIsSkipped() {
        commit(message("it", "một", "a"));
        now.addAndGet(299_999);
        commit(message("it", "hai", "a"));
        assertThat(notices.all).extracting(ElearningNotice::preview).containsExactly("một");

        now.addAndGet(1);
        commit(message("it", "ba", "a"));
        commit(message("a", "bốn", "it"));
        assertThat(notices.all).extracting(ElearningNotice::preview).containsExactly("một", "ba", "bốn");
        assertThat(notices.all.getLast().portal()).isEqualTo("lcms");
        assertThat(notices.all.getLast().actionUrl()).isEqualTo("/admin/support?conversation=ticket");
    }

    @Test
    void imageOnlyPreviewSaysDaGuiAnh() {
        commit(message("it", "", "a"));

        assertThat(notices.all).extracting(ElearningNotice::preview).containsExactly("Đã gửi ảnh");
    }

    @Test
    void revokedStaffGetsNoPreview() {
        when(users.findActiveUserIdsHoldingPermission(anyString(), anyString(), any())).thenReturn(List.of());

        commit(message("a", "lỗi", "it"));

        assertThat(notices.all).isEmpty();
    }

    @Test
    void ticketOfAnUnlistedSupporterNotifiesTheOthers() {
        when(users.findActiveUserIdsHoldingPermission(anyString(), anyString(), any())).thenReturn(List.of("it", "it2"));
        jdbc.update("insert into chat_user_settings (tenant_id, user_id, support_unlisted) values ('t', 'it', true)");
        try {
            commit(message("a", "lỗi", "it"));
        } finally {
            jdbc.update("delete from chat_user_settings");
        }

        assertThat(notices.all).singleElement()
                .satisfies(n -> assertThat(n.recipientUserIds()).containsExactly("it2"));
    }

    @Test
    void newSupportTicketNotifiesOfflineSupportStaff() {
        // The requester holds the permission too: the sender is still not told.
        when(users.findActiveUserIdsHoldingPermission(anyString(), anyString(), any()))
                .thenReturn(List.of("a", "it", "it2"));
        presence.join("t", "it2");
        MessageView first = new MessageView("m1", "fresh", "a", "lỗi", List.of(), List.of(), null, 0, false,
                Instant.EPOCH);

        commit(new ChatMessageSent("t", "fresh", first, List.of()));
        commit(new ChatMessageSent("t", "fresh", first, List.of()));

        assertThat(notices.all).singleElement().satisfies(n -> {
            assertThat(n.recipientUserIds()).containsExactly("it");
            assertThat(n.portal()).isEqualTo("lcms");
            assertThat(n.actionUrl()).isEqualTo("/admin/support?conversation=fresh");
        });
    }

    @Test
    void supportStaffAreLookedUpOncePerEvent() {
        when(users.findActiveUserIdsHoldingPermission(anyString(), anyString(), any()))
                .thenReturn(List.of("it", "it2"));
        MessageView first = new MessageView("m1", "fresh", "a", "lỗi", List.of(), List.of(), null, 0, false,
                Instant.EPOCH);

        commit(new ChatMessageSent("t", "fresh", first, List.of()));

        assertThat(notices.all).hasSize(2);
        verify(users, times(1)).findActiveUserIdsHoldingPermission(anyString(), anyString(), any());
    }

    @Test
    void supportStatusChangeNotifiesRequester() {
        commit(message("it", "đang xem", "a"));
        commit(new ChatSupportStatusChanged("t", "ticket", "IN_PROGRESS", "a", "it"));
        commit(new ChatSupportStatusChanged("t", "ticket", "DONE", "a", "it"));
        commit(new ChatSupportStatusChanged("t", "ticket", "OPEN", "a", "it"));
        commit(new ChatSupportStatusChanged("t", "ticket", "DONE", "a", "a"));

        assertThat(notices.all).filteredOn(n -> n.eventType().equals("CHAT_SUPPORT_STATUS"))
                .extracting(ElearningNotice::title).containsExactly("Báo lỗi: Đang xử lý", "Báo lỗi: Đã xong");
        assertThat(notices.all).allSatisfy(n -> assertThat(n.recipientUserIds()).containsExactly("a"));
    }
}
