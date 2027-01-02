package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportDetail;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportPersonView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SanctionView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportMemberView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportStaffView;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Support queue and reported messages: who may see a report, its context, and ticket status changes. */
@Testcontainers(disabledWithoutDocker = true)
class ChatModerationServiceIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_chat")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    static final ChatActor A = new ChatActor("t", "a", false);
    static final ChatActor B = new ChatActor("t", "b", false);
    /** Homeroom of 9A1 and 9A2; T3 only teaches 9A1. */
    static final ChatActor T1 = new ChatActor("t", "t1", false);
    static final ChatActor T2 = new ChatActor("t", "t2", false);
    static final ChatActor T3 = new ChatActor("t", "t3", false);
    static final ChatActor IT = new ChatActor("t", "it", true);
    static final ChatActor ADMIN = new ChatActor("t", "boss", true, true);

    static JdbcTemplate jdbc;
    static ChatService chat;
    static ChatModerationService moderation;
    static ChatSanctions sanctions;
    static final List<Object> events = new ArrayList<>();

    @BeforeAll
    static void seed() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK)
                .load()
                .migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));

        for (String id : new String[] {"a", "b", "t1", "t2", "t3", "it", "boss"}) {
            jdbc.update("insert into users (id, created_at, updated_at, tenant_id, full_name, email, status)"
                    + " values (?, now(), now(), 't', ?, ?, 'ACTIVE')", id, "Name " + id, id + "@x.test");
        }
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name)"
                + " values ('school', now(), now(), 't', 'School')");
        for (String[] room : new String[][] {{"9A1", "t1"}, {"9A2", "t2"}}) {
            jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, status,"
                    + " homeroom_teacher_id) values (?, now(), now(), 't', 'school', ?, 'ACTIVE', ?)",
                    room[0], "Lớp " + room[0], room[1]);
        }
        jdbc.update("insert into class_teachers (id, created_at, updated_at, tenant_id, academic_class_id, teacher_user_id)"
                + " values ('ct', now(), now(), 't', '9A1', 't3')");
        LmsStudentIdentityLookup identities = mock(LmsStudentIdentityLookup.class);
        when(identities.byAuthUser(anyString(), anyString())).thenAnswer(call -> {
            String userId = call.getArgument(1);
            return jdbc.query("select id, academic_class_id from lms_students where auth_user_id = ?",
                            (rs, row) -> new StudentIdentity(rs.getString(1), userId, rs.getString(2), null,
                                    "HS " + userId, "ACTIVE"), userId)
                    .stream().findFirst().orElse(StudentIdentity.NONE);
        });
        for (String id : new String[] {"a", "b"}) {
            jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, auth_user_id,"
                    + " full_name, status, preview) values (?, now(), now(), 't', '9A1', ?, ?, 'ACTIVE', false)",
                    "s-" + id, id, "HS " + id);
        }
        ChatAccessPolicy policy = new ChatAccessPolicy(jdbc, identities);
        chat = new ChatService(jdbc, policy, identities, events::add, JsonMapper.builder().build());
        UserRepository users = mock(UserRepository.class);
        when(users.findActiveUserIdsHoldingPermission(eq("t"), eq("support.ticket.manage"), any()))
                .thenReturn(List.of("it"));
        when(users.findActiveUserIdsHoldingRole("t", "system.super_admin")).thenReturn(List.of("boss"));
        moderation = new ChatModerationService(jdbc, chat, policy, identities, users, events::add,
                sanctions = new ChatSanctions(jdbc, policy, events::add));
    }

    @BeforeEach
    void clean() {
        jdbc.update("delete from chat_conversations");
        jdbc.update("delete from chat_user_settings");
        jdbc.update("delete from chat_sanctions");
        jdbc.update("delete from chat_banned_words");
        jdbc.update("delete from chat_word_settings");
        jdbc.update("update lms_students set academic_class_id = '9A1'");
        events.clear();
    }

    @Test
    void nonStaffCannotListSupportQueue() {
        chat.createSupport(A, "lỗi", null, null, "s1");

        assertThatThrownBy(() -> moderation.supportQueue(A, null, null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.supportQueue(T1, null, null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.updateSupport(A, "x", "DONE", null)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void supportQueueFiltersByStatusAssigneeAndCursor() {
        String older = chat.createSupport(A, "một", null, null, "s1").id();
        String newer = chat.createSupport(B, "hai", null, null, "s2").id();
        chat.openDirect(A, "t1");
        chat.send(IT, older, "Đang xem", null, null, "r1");

        assertThat(moderation.supportQueue(IT, null, null, null)).extracting(ConversationView::id)
                .containsExactly(older, newer);
        assertThat(moderation.supportQueue(IT, "OPEN", null, null)).extracting(ConversationView::id).containsExactly(newer);
        assertThat(moderation.supportQueue(IT, null, "it", null)).extracting(ConversationView::id).containsExactly(older);
        String cursor = moderation.supportQueue(IT, null, null, null).getFirst().lastMessageAt().toString();
        assertThat(moderation.supportQueue(IT, null, null, cursor)).extracting(ConversationView::id).containsExactly(newer);
        assertThatThrownBy(() -> moderation.supportQueue(IT, "NOPE", null, null)).isInstanceOf(BadRequestException.class);
        assertThat(moderation.supportQueue(new ChatActor("other", "it", true), null, null, null)).isEmpty();
    }

    @Test
    void updateSupportPublishesStatusChanged() {
        String id = chat.createSupport(A, "lỗi", null, null, "s1").id();
        events.clear();

        ConversationView done = moderation.updateSupport(IT, id, "DONE", "it");

        assertThat(done.supportStatus()).isEqualTo("DONE");
        assertThat(done.assigneeUserId()).isEqualTo("it");
        assertThat(events).containsExactly(new ChatSupportStatusChanged("t", id, "DONE", "a", "it"));
        events.clear();
        assertThat(moderation.updateSupport(IT, id, "DONE", null).assigneeUserId()).isEqualTo("it");
        assertThat(moderation.updateSupport(IT, id, null, "").assigneeUserId()).isNull();
        assertThat(events).isEmpty();

        assertThatThrownBy(() -> moderation.updateSupport(IT, id, "CLOSED", null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> moderation.updateSupport(IT, id, null, "ghost")).isInstanceOf(BadRequestException.class);
        String direct = chat.openDirect(A, "t1").id();
        assertThatThrownBy(() -> moderation.updateSupport(IT, direct, "DONE", null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void onlySupportStaffAndSuperAdminsCanBeAssigned() {
        String id = chat.createSupport(A, "lỗi", null, null, "s1").id();

        for (String other : new String[] {"a", "t1", "ghost"}) {
            assertThatThrownBy(() -> moderation.updateSupport(IT, id, "DONE", other))
                    .as(other).isInstanceOf(BadRequestException.class);
        }
        assertThat(moderation.supportQueue(IT, "OPEN", null, null)).extracting(ConversationView::id).containsExactly(id);
        assertThat(moderation.updateSupport(IT, id, null, "boss").assigneeUserId()).isEqualTo("boss");
        assertThat(moderation.updateSupport(IT, id, null, "it").assigneeUserId()).isEqualTo("it");
    }

    @Test
    void supportContextIsForSupportStaffOnly() {
        JsonNode device = JsonMapper.builder().build().readTree("{\"path\":\"/student\"}");
        String id = chat.createSupport(A, "lỗi", null, device, "s1").id();
        String bare = chat.createSupport(A, "lỗi", null, null, "s2").id();

        assertThat(JsonMapper.builder().build().readTree(moderation.supportContext(IT, id))).isEqualTo(device);
        assertThat(moderation.supportContext(IT, bare)).isNull();
        assertThatThrownBy(() -> moderation.supportContext(A, id)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.supportContext(new ChatActor("other", "it", true), id))
                .isInstanceOf(ResourceNotFoundException.class);
        String direct = chat.openDirect(A, "t1").id();
        assertThatThrownBy(() -> moderation.supportContext(IT, direct)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void supportStaffListsHoldersAndSuperAdminsForEveryChatUser() {
        assertThat(moderation.supportStaff(IT)).containsExactly(new SupportStaffView("boss", "Name boss"),
                new SupportStaffView("it", "Name it"));
        // Teachers and students see the same list: it is their «IT» contact group.
        assertThat(moderation.supportStaff(T1)).isEqualTo(moderation.supportStaff(IT));
    }

    @Test
    void unlistedSupporterLeavesTheListAndTheirTicketsGoBackToTheOthers() {
        String id = chat.createSupport(A, "lỗi", null, null, "s1").id();
        chat.send(IT, id, "Đang xem", null, null, "r1");
        assertThat(moderation.unclaimedTicketAudience("t", id)).isEmpty();

        moderation.setSupportMember(IT, "it", false);

        assertThat(moderation.supportStaff(T1)).containsExactly(new SupportStaffView("boss", "Name boss"));
        assertThat(moderation.supportMembers(IT)).containsExactly(new SupportMemberView("boss", "Name boss", true),
                new SupportMemberView("it", "Name it", false));
        assertThat(moderation.unclaimedTicketAudience("t", id)).containsExactly("boss");
        assertThatThrownBy(() -> moderation.updateSupport(IT, id, null, "it")).isInstanceOf(BadRequestException.class);
        // The old conversation still opens, for the requester and for them.
        assertThat(chat.messages(A, id, null, 20)).hasSize(2);
        assertThat(chat.messages(IT, id, null, 20)).hasSize(2);

        assertThatThrownBy(() -> moderation.setSupportMember(IT, "boss", false)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> moderation.setSupportMember(IT, "t1", true)).isInstanceOf(BadRequestException.class);
        moderation.setSupportMember(IT, "it", true);
        assertThat(moderation.supportStaff(T1)).hasSize(2);
    }

    @Test
    void homeroomSeesReportOfOwnClass() {
        String messageId = reportedDirect();

        ReportView report = moderation.reports(T1, true).getFirst();
        assertThat(report.message().id()).isEqualTo(messageId);
        assertThat(report.reason()).isEqualTo("nói tục");
        assertThat(report.reporterId()).isEqualTo("b");
        assertThat(moderation.reportDetail(T1, report.id()).report()).isEqualTo(report);
        assertThat(moderation.reports(IT, true)).hasSize(1);
        assertThat(moderation.reports(T2, true)).isEmpty();
        for (ChatActor other : List.of(T2, T3, A)) {
            assertThatThrownBy(() -> moderation.reportDetail(other, report.id())).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> moderation.resolveReport(other, report.id())).isInstanceOf(ForbiddenException.class);
        }
        assertThatThrownBy(() -> moderation.reports(A, true)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.reports(T3, true)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.reportDetail(new ChatActor("other", "it", true), report.id()))
                .isInstanceOf(ResourceNotFoundException.class);

        moderation.resolveReport(T1, report.id());
        moderation.resolveReport(IT, report.id()); // keeps the first resolver
        assertThat(moderation.reports(T1, true)).isEmpty();
        assertThat(moderation.reports(T1, false)).singleElement().extracting(ReportView::resolvedBy).isEqualTo("t1");
    }

    @Test
    void reportNamesTheSenderAndReporterWithClassAndSchool() {
        reportedDirect();
        jdbc.update("update lms_students set academic_class_id = '9A2' where auth_user_id = 'a'");
        ReportPersonView sender = new ReportPersonView("a", "Name a", "Lớp 9A2", "School");
        ReportPersonView reporter = new ReportPersonView("b", "Name b", "Lớp 9A1", "School");

        ReportView report = moderation.reports(IT, true).getFirst();

        assertThat(report.sender()).isEqualTo(sender);
        assertThat(report.reporter()).isEqualTo(reporter);
        // The reporter wrote nothing here.
        assertThat(moderation.reportDetail(IT, report.id()).people()).containsExactly(sender);
    }

    @Test
    void reportOfSomeoneWhoIsNoStudentHasOnlyTheirName() {
        String conversationId = chat.openDirect(A, "t1").id();
        String messageId = chat.send(T1, conversationId, "x", List.of(), null, "k").id();
        chat.report(A, messageId, "lý do");

        assertThat(moderation.reports(IT, true).getFirst().sender())
                .isEqualTo(new ReportPersonView("t1", "Name t1", null, null));
    }

    @Test
    void homeroomStillSeesReportsWhileTheClassIsLocked() {
        reportedDirect();
        ChatPeerLocks locks = new ChatPeerLocks(jdbc, event -> { });
        locks.set(IT, true, "TENANT", null, true);
        try {
            ReportView report = moderation.reports(T1, true).getFirst();
            assertThat(moderation.reportDetail(T1, report.id()).report()).isEqualTo(report);
        } finally {
            locks.set(IT, true, "TENANT", null, false);
        }
    }

    @Test
    void homeroomParticipantCannotSeeReport() {
        String id = chat.openDirect(A, "t1").id();
        chat.report(A, send(T1, id, "gắt"), "gắt");

        String reportId = moderation.reports(IT, true).getFirst().id();
        assertThat(moderation.reports(T1, true)).isEmpty();
        assertThatThrownBy(() -> moderation.reportDetail(T1, reportId)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.resolveReport(T1, reportId)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void reportFollowsTheCurrentClassNotTheStoredOne() {
        reportedDirect();
        String reportId = moderation.reports(T1, true).getFirst().id();

        jdbc.update("update lms_students set academic_class_id = '9A2' where id = 's-b'");
        for (ChatActor teacher : List.of(T1, T2)) { // no shared class: staff only
            assertThatThrownBy(() -> moderation.reportDetail(teacher, reportId)).isInstanceOf(ForbiddenException.class);
        }
        assertThat(moderation.reportDetail(IT, reportId).context()).hasSize(1);

        jdbc.update("update lms_students set academic_class_id = '9A2'");
        assertThatThrownBy(() -> moderation.reportDetail(T1, reportId)).isInstanceOf(ForbiddenException.class);
        assertThat(moderation.reportDetail(T2, reportId).context()).hasSize(1);
    }

    @Test
    void supportReportFollowsTheRequestersCurrentClass() {
        String id = chat.createSupport(A, "lỗi", null, null, "s1").id();
        chat.report(A, send(IT, id, "tự xử đi"), "thái độ");
        String reportId = moderation.reports(IT, true).getFirst().id();

        assertThat(moderation.reportDetail(T1, reportId).context()).hasSize(2);
        jdbc.update("update lms_students set academic_class_id = '9A2' where id = 's-a'");
        assertThatThrownBy(() -> moderation.reportDetail(T1, reportId)).isInstanceOf(ForbiddenException.class);
        assertThat(moderation.reports(T2, true)).extracting(ReportView::id).containsExactly(reportId);
    }

    @Test
    void reportDetailReturnsTenBeforeAndAfter() {
        String id = oldPeerChat();
        String other = chat.openDirect(A, "t1").id();
        send(A, other, "hội thoại khác");
        OffsetDateTime start = OffsetDateTime.now().minusHours(1);
        for (int i = 1; i <= 25; i++) {
            jdbc.update("insert into chat_messages (tenant_id, id, conversation_id, sender_id, body, idempotency_key,"
                    + " created_at) values ('t', ?, ?, 'a', ?, ?, ?)",
                    "m" + i, id, String.valueOf(i), "seed" + i, start.plusSeconds(i));
        }
        oldReport("m13", "x");

        ReportDetail detail = moderation.reportDetail(IT, moderation.reports(IT, true).getFirst().id());

        assertThat(detail.report().conversationId()).isEqualTo(id);
        assertThat(detail.context()).extracting(MessageView::body)
                .containsExactlyElementsOf(IntStream.rangeClosed(3, 23).mapToObj(String::valueOf).toList());
    }

    @Test
    void staffCannotReadUnreportedDirect() {
        String id = oldPeerChat();
        oldMessage(id, "riêng");

        assertThatThrownBy(() -> chat.messages(IT, id, null, 30)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(moderation.supportQueue(IT, null, null, null)).isEmpty();
        assertThat(moderation.reports(IT, false)).isEmpty();
    }

    /** A bad message of A in the class room, reported by B; returns the report. */
    private static String reportedInRoom(String key) {
        String room = chat.list(A, "ROOM", null, 0).getFirst().id();
        chat.list(B, "ROOM", null, 0);
        String message = chat.send(A, room, "bậy " + key, null, null, key).id();
        chat.report(B, message, "nói tục");
        return moderation.reports(IT, true).getFirst().id();
    }

    private static ReportDetail detail(ChatActor actor, String reportId) {
        return moderation.reportDetail(actor, reportId);
    }

    @Test
    void theStepsGrowWithEachOffenceAndOnlyAsFarAsTheActorMayGo() {
        String[] steps = {"REMIND", "LOCK", "LOCK", "LOCK_OPEN"};
        Integer[] days = {null, 1, 7, null};
        for (int time = 0; time < steps.length; time++) {
            String report = reportedInRoom("k" + time);
            ReportDetail asAdmin = detail(ADMIN, report);
            assertThat(asAdmin.report().offenceNo()).isEqualTo(time + 1);
            assertThat(asAdmin.actions()).containsExactly("DISMISS", "REMIND", "LOCK", "LOCK_OPEN");
            assertThat(asAdmin.suggested()).isEqualTo(steps[time]);
            assertThat(asAdmin.suggestedDays()).isEqualTo(days[time]);
            assertThat(asAdmin.history()).hasSize(time);
            assertThat(asAdmin.homeroomName()).isEqualTo("Name t1");
            assertThat(detail(T1, report).actions()).containsExactly("DISMISS", "REMIND", "LOCK");
            assertThat(detail(T1, report).suggested()).isEqualTo(time == 3 ? "LOCK" : steps[time]);
            assertThat(detail(IT, report).actions()).containsExactly("DISMISS");
            moderation.handleReport(ADMIN, report, steps[time], days[time], null);
            // The next message needs an open room again.
            sanctions.list(ADMIN, true).forEach(lock -> sanctions.lift(ADMIN, lock.id()));
        }
        assertThat(sanctions.list(T1, false)).extracting(SanctionView::offenceNo).containsExactly(4, 3, 2, 1);
        assertThat(sanctions.list(T2, false)).isEmpty();
        assertThatThrownBy(() -> sanctions.list(T3, false)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> sanctions.list(A, false)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aLockHidesTheMessageAndClosesRoomsButNotTheTeacher() {
        String report = reportedInRoom("k");
        String room = detail(ADMIN, report).report().conversationId();
        String messageId = detail(ADMIN, report).report().message().id();
        String teacher = chat.openDirect(A, "t1").id();
        events.clear();

        moderation.handleReport(T1, report, "LOCK", 1, "Em nhắn lịch sự nhé");

        assertThat(chat.messages(B, room, null, 0)).singleElement().satisfies(message -> {
            assertThat(message.hidden()).isTrue();
            assertThat(message.body()).isEmpty();
        });
        assertThat(detail(ADMIN, report).report().message().body()).isEqualTo("bậy k");
        assertThatThrownBy(() -> chat.send(A, room, "x", null, null, "x")).isInstanceOf(ForbiddenException.class);
        assertThat(chat.send(A, teacher, "em xin lỗi", null, null, "y").body()).isEqualTo("em xin lỗi");
        assertThat(chat.send(B, room, "ok", null, null, "z").body()).isEqualTo("ok");
        ConversationView mine = chat.list(A, "ROOM", null, 0).getFirst();
        assertThat(mine.readOnly()).isTrue();
        assertThat(mine.memberLock().note()).isEqualTo("Em nhắn lịch sự nhé");
        assertThat(mine.memberLock().until()).isNotNull();
        assertThat(chat.list(B, "ROOM", null, 0).getFirst().memberLock()).isNull();
        assertThat(events).contains(new ChatMessageHidden("t", room, messageId), new ChatStudentLockChanged("t", "a"));
        // The student is told, without the name of who reported; the homeroom teacher did it, so only the student.
        assertThat(events.stream().filter(ElearningNotice.class::isInstance).map(ElearningNotice.class::cast)
                .filter(notice -> notice.eventType().equals("CHAT_SANCTION"))).singleElement().satisfies(notice -> {
                    assertThat(notice.recipientUserIds()).containsExactly("a");
                    assertThat(notice.title()).startsWith("Em bị khoá chat đến ");
                    assertThat(notice.preview()).contains("Em nhắn lịch sự nhé").doesNotContain("Name b");
                });
        assertThat(moderation.reports(IT, true)).isEmpty();
        assertThatThrownBy(() -> moderation.handleReport(ADMIN, report, "DISMISS", null, null))
                .isInstanceOf(BadRequestException.class).hasMessage("CHAT_REPORT_HANDLED");

        // Over by itself once the time has passed.
        jdbc.update("update chat_sanctions set locked_until = now() - interval '1 second'");
        assertThat(sanctions.list(ADMIN, true)).isEmpty();
        assertThat(chat.send(A, room, "em chào", null, null, "later").body()).isEqualTo("em chào");
    }

    @Test
    void whoMayLockAndLift() {
        String report = reportedInRoom("k");
        assertThatThrownBy(() -> moderation.handleReport(T1, report, "LOCK_OPEN", null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.handleReport(IT, report, "REMIND", null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.handleReport(T2, report, "DISMISS", null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.handleReport(ADMIN, report, "LOCK", 30, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> moderation.handleReport(ADMIN, report, "REMIND", 1, null)).isInstanceOf(BadRequestException.class);
        moderation.handleReport(ADMIN, report, "LOCK_OPEN", null, null);

        SanctionView lock = sanctions.list(T1, true).getFirst();
        assertThat(lock.lockedUntil()).isNull();
        assertThat(lock.canLift()).isFalse();
        assertThatThrownBy(() -> sanctions.lift(T1, lock.id())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> sanctions.lift(new ChatActor("other", "boss", true, true), lock.id()))
                .isInstanceOf(ResourceNotFoundException.class);
        sanctions.lift(ADMIN, lock.id());
        sanctions.lift(ADMIN, lock.id());
        assertThat(sanctions.list(ADMIN, true)).isEmpty();

        String second = reportedInRoom("k2");
        moderation.handleReport(T1, second, "LOCK", 7, null);
        assertThat(sanctions.list(T1, true).getFirst().canLift()).isTrue();
        sanctions.lift(T1, sanctions.list(T1, true).getFirst().id());
        assertThat(sanctions.list(T1, true)).isEmpty();
    }

    @Test
    void nothingWrongLeavesTheMessageAndTellsNobody() {
        String report = reportedInRoom("k");
        String room = detail(ADMIN, report).report().conversationId();
        events.clear();
        moderation.handleReport(IT, report, "DISMISS", null, null);

        assertThat(chat.messages(B, room, null, 0).getFirst().body()).isEqualTo("bậy k");
        assertThat(events).isEmpty();
        assertThat(sanctions.list(ADMIN, false)).singleElement().extracting(SanctionView::offenceNo).isNull();
    }

    @Test
    void bannedWordsStopOrMaskStudentsOnly() {
        ChatWordFilter words = new ChatWordFilter(jdbc);
        words.add(ADMIN, List.of(" Đồ  Ngốc ", "xyz"));
        String room = chat.list(A, "ROOM", null, 0).getFirst().id();

        assertThatThrownBy(() -> chat.send(A, room, "đồ ngốc", null, null, "1")).hasMessage("CHAT_BANNED_WORD");
        assertThat(chat.send(T1, chat.openDirect(T1, "a").id(), "đồ ngốc", null, null, "2").body()).isEqualTo("đồ ngốc");
        assertThat(chat.createSupport(A, "bạn nói xyz", null, null, "3").lastMessage().body()).contains("xyz");
        words.setMode(ADMIN, "MASK");
        assertThat(chat.send(A, room, "Mày là DO NGOC à, x.y.z!", null, null, "4").body()).isEqualTo("Mày là *** à, ***!");
        words.remove(ADMIN, "xyz");
        assertThat(words.list(ADMIN).words()).containsExactly("đồ ngốc");
        assertThat(words.list(new ChatActor("other", "x", true, true)).words()).isEmpty();
        assertThatThrownBy(() -> words.add(ADMIN, List.of("a"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> words.setMode(ADMIN, "x")).isInstanceOf(BadRequestException.class);
    }

    private static String reportedDirect() {
        String id = oldPeerChat();
        String messageId = oldMessage(id, "xấu");
        oldReport(messageId, "nói tục");
        return messageId;
    }

    /** B's report of a message in a chat B no longer sees. */
    private static void oldReport(String messageId, String reason) {
        jdbc.update("insert into chat_message_reports (tenant_id, id, message_id, reporter_id, reason)"
                + " values ('t', ?, ?, 'b', ?)", "report-" + messageId, messageId, reason);
    }

    /** A private chat of two students, made before they were stopped from messaging each other. */
    private static String oldPeerChat() {
        jdbc.update("insert into chat_conversations (tenant_id, id, kind, academic_class_id, direct_key, created_by)"
                + " values ('t', 'peers', 'DIRECT', '9A1', 'a:b', 'a')");
        jdbc.update("insert into chat_participants (tenant_id, conversation_id, user_id, role)"
                + " values ('t', 'peers', 'a', 'STUDENT'), ('t', 'peers', 'b', 'STUDENT')");
        return "peers";
    }

    private static String oldMessage(String conversationId, String body) {
        jdbc.update("insert into chat_messages (tenant_id, id, conversation_id, sender_id, body, idempotency_key, created_at)"
                + " values ('t', 'old', ?, 'a', ?, 'old', now())", conversationId, body);
        return "old";
    }

    private static String send(ChatActor actor, String conversationId, String body) {
        return chat.send(actor, conversationId, body, null, null, UUID.randomUUID().toString()).id();
    }
}
