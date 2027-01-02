package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.request.quiz.MediaRequests.MediaPresignRequest;
import com.erg.ergspringboot.common.response.quiz.MediaResponses.MediaPresignResponse;
import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.elearning.ChatOperations;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.AttachmentView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.web.ElearningMediaController;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lcms.LcmsOperations;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Conversations and messages: who may read and write, idempotency, limits, read state, hearts, reports, events. */
@Testcontainers(disabledWithoutDocker = true)
class ChatServiceIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_chat")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    static final ChatActor A = new ChatActor("t", "a", false);
    static final ChatActor B = new ChatActor("t", "b", false);
    static final ChatActor T2 = new ChatActor("t", "t2", false);
    static final ChatActor C = new ChatActor("t", "c", false);
    static final ChatActor IT = new ChatActor("t", "it", true);

    static JdbcTemplate jdbc;
    static ChatService chat;
    static LmsStudentIdentityLookup identities;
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

        for (String id : new String[] {"a", "b", "c", "t1", "t2", "it"}) {
            jdbc.update("insert into users (id, created_at, updated_at, tenant_id, full_name, email, status)"
                    + " values (?, now(), now(), 't', ?, ?, 'ACTIVE')", id, "Name " + id, id + "@x.test");
        }
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name)"
                + " values ('school', now(), now(), 't', 'School')");
        for (String[] room : new String[][] {{"9A1", "t1"}, {"9A2", null}}) {
            jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, status,"
                    + " homeroom_teacher_id) values (?, now(), now(), 't', 'school', ?, 'ACTIVE', ?)",
                    room[0], "Lớp " + room[0], room[1]);
        }
        jdbc.update("insert into class_teachers (id, created_at, updated_at, tenant_id, academic_class_id, teacher_user_id)"
                + " values ('ct', now(), now(), 't', '9A1', 't2')");
        identities = mock(LmsStudentIdentityLookup.class);
        when(identities.byAuthUser(anyString(), anyString())).thenReturn(StudentIdentity.NONE);
        for (String[] student : new String[][] {{"a", "9A1"}, {"b", "9A1"}, {"c", "9A2"}}) {
            jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, auth_user_id,"
                    + " full_name, status, preview) values (?, now(), now(), 't', ?, ?, ?, 'ACTIVE', false)",
                    "s-" + student[0], student[1], student[0], "HS " + student[0]);
            when(identities.byAuthUser("t", student[0])).thenReturn(new StudentIdentity(
                    "s-" + student[0], student[0], student[1], null, "HS " + student[0], "ACTIVE"));
        }
        chat = new ChatService(jdbc, new ChatAccessPolicy(jdbc, identities), identities, events::add, JsonMapper.builder().build());
    }

    @BeforeEach
    void clean() {
        jdbc.update("delete from chat_conversations");
        jdbc.update("delete from chat_peer_locks");
        jdbc.update("delete from media_assets");
        jdbc.update("update lms_students set academic_class_id = '9A1' where id in ('s-a', 's-b')");
        events.clear();
    }

    @Test
    void unreadCountAddsUpEveryConversationUntilRead() {
        String direct = chat.openDirect(A, "t2").id();
        send(A, direct, "một");
        MessageView last = send(A, direct, "hai");
        String ticket = chat.createSupport(T2, "lỗi", null, null, "unread-s").id();
        chat.send(IT, ticket, "Đang xem", null, null, "unread-r");

        assertThat(chat.unreadCount(T2)).isEqualTo(3);
        assertThat(chat.unreadCount(A)).isZero();
        chat.markRead(T2, direct, last.id());
        assertThat(chat.unreadCount(T2)).isEqualTo(1);
        send(T2, ticket, "vẫn lỗi");
        assertThat(chat.unreadCount(IT)).as("joined staff count their tickets").isEqualTo(2);
        assertThat(chat.unreadCount(new ChatActor("t", "it", false))).as("revoked staff see none").isZero();
    }

    @Test
    void setPresenceHiddenStoresTheChoiceAndAnnouncesOnlyChanges() {
        jdbc.update("delete from chat_user_settings");

        chat.setPresenceHidden(A, true);
        chat.setPresenceHidden(A, true);

        assertThat(jdbc.queryForObject("select hide_presence from chat_user_settings where user_id = 'a'",
                Boolean.class)).isTrue();
        assertThat(events).containsExactly(new ChatPresenceHiddenChanged("t", "a", true));
        chat.setPresenceHidden(A, false);
        assertThat(jdbc.queryForObject("select hide_presence from chat_user_settings where user_id = 'a'",
                Boolean.class)).isFalse();
        assertThat(events).last().isEqualTo(new ChatPresenceHiddenChanged("t", "a", false));
    }

    @Test
    void presenceHiddenDefaultsToFalseAndFollowsTheSetting() {
        jdbc.update("delete from chat_user_settings");

        assertThat(chat.presenceHidden(A)).isFalse();
        chat.setPresenceHidden(A, true);
        assertThat(chat.presenceHidden(A)).isTrue();
        assertThat(chat.presenceHidden(B)).isFalse();
        assertThat(chat.presenceHidden(new ChatActor("other", "a", false))).isFalse();
    }

    @Test
    void openDirectTwiceReturnsSameConversation() {
        ConversationView first = chat.openDirect(A, "t2");
        ConversationView second = chat.openDirect(T2, "a");

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(first.kind()).isEqualTo("DIRECT");
        assertThat(first.title()).isEqualTo("Name t2");
        assertThat(second.title()).isEqualTo("Name a");
        assertThat(first.supportStatus()).isNull();
        assertThat(first.readOnly()).isFalse();
        assertThat(first.participants()).extracting("userId", "role")
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("a", "STUDENT"),
                        org.assertj.core.groups.Tuple.tuple("t2", "TEACHER"));
        assertThat(jdbc.queryForObject("select direct_key from chat_conversations", String.class)).isEqualTo("a:t2");
        assertThat(chat.openDirect(A, "t1").participants()).filteredOn(p -> p.userId().equals("t1"))
                .extracting("role").containsExactly("TEACHER");
    }

    @Test
    void openDirectAcrossClassesForbidden() {
        assertThatThrownBy(() -> chat.openDirect(A, "c")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> chat.openDirect(A, "it")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> chat.openDirect(A, "a")).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void studentsNeverMessageEachOtherInPrivate() {
        assertThatThrownBy(() -> chat.openDirect(A, "b")).isInstanceOf(ForbiddenException.class);
        for (List<String> members : List.of(List.of("b", "t1"), List.of("t1", "t2"))) {
            assertThatThrownBy(() -> chat.createGroup(A, "Nhóm", members)).isInstanceOf(ForbiddenException.class);
        }
        String group = chat.createGroup(T2, "Nhóm Toán", List.of("a", "b")).id();
        String room = chat.list(A, "ROOM", null, 0).getFirst().id();

        send(A, group, "trong nhóm của thầy");
        send(A, room, "cả lớp ơi");
        assertThat(chat.list(A, null, null, 0)).noneMatch(ConversationView::readOnly);

        jdbc.update("update chat_conversations set created_by = 'b' where id = ?", group);
        assertThatThrownBy(() -> send(A, group, "x")).as("a group a student owns").hasMessage("CHAT_LOCKED");
        send(T2, group, "cô vẫn nhắn được");
        assertThat(chat.contacts(A)).as("still listed for @ and presence").extracting(ChatContact::userId).contains("b");
    }

    @Test
    void oldChatsWithOnlyStudentsAreHidden() {
        String peers = oldPeerChat();
        String group = chat.createGroup(T2, "Nhóm Toán", List.of("a", "b")).id();
        for (String id : List.of(peers, group)) {
            jdbc.update("insert into chat_messages (tenant_id, id, conversation_id, sender_id, body, idempotency_key,"
                    + " created_at) values ('t', ?, ?, 'a', 'cũ', ?, now())", (id.equals(peers) ? "old-1" : "old-2"), id, "old-" + id);
        }
        assertThat(chat.unreadCount(B)).as("only the group with a teacher").isEqualTo(1);

        jdbc.update("delete from chat_participants where conversation_id = ? and user_id = 't2'", group);

        assertThat(chat.unreadCount(B)).isZero();
        assertThat(chat.list(B, null, null, 0)).extracting(ConversationView::id).doesNotContain(peers, group);
        for (String id : List.of(peers, group)) {
            assertThatThrownBy(() -> chat.messages(B, id, null, 30)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> send(B, id, "x")).isInstanceOf(ResourceNotFoundException.class);
        }
        assertThat(count("chat_messages")).as("hidden, not deleted").isEqualTo(2);
    }

    @Test
    void anOldChatBetweenStudentsAnswersNotFoundToEveryActionAndKeepsItsRows() {
        String peers = oldPeerChat();
        jdbc.update("insert into chat_messages (tenant_id, id, conversation_id, sender_id, body, idempotency_key,"
                + " created_at) values ('t', 'old', ?, 'a', 'cũ', 'old', now())", peers);

        for (ChatActor student : List.of(A, B)) {
            assertThatThrownBy(() -> chat.requireReadable(student, peers)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> chat.markRead(student, peers, "old")).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> chat.react(student, "old", "\uD83D\uDC4D"))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> chat.report(student, "old", "x")).isInstanceOf(ResourceNotFoundException.class);
        }
        assertThat(count("chat_conversations where id = 'peers'")).isEqualTo(1);
        assertThat(count("chat_participants where conversation_id = 'peers'")).isEqualTo(2);
        assertThat(count("chat_messages")).isEqualTo(1);
    }

    @Test
    void anOldStudentGroupWithATeacherIsStillReadAndStudentsCannotWrite() {
        String group = chat.createGroup(T2, "Nhóm Toán", List.of("a", "b")).id();
        String messageId = send(T2, group, "bài cũ").id();
        jdbc.update("update chat_conversations set created_by = 'b' where id = ?", group);

        for (ChatActor student : List.of(A, B)) {
            assertThat(chat.list(student, "GROUP", null, 30)).singleElement().satisfies(row -> {
                assertThat(row.id()).isEqualTo(group);
                assertThat(row.peerLocked()).isTrue();
                assertThat(row.readOnly()).isTrue();
                assertThat(row.lastMessage().body()).isEqualTo("bài cũ");
            });
            assertThat(chat.messages(student, group, null, 30)).extracting(MessageView::body).containsExactly("bài cũ");
            assertThatThrownBy(() -> send(student, group, "x")).hasMessage("CHAT_LOCKED");
            assertThatThrownBy(() -> chat.react(student, messageId, "\uD83D\uDC4D")).hasMessage("CHAT_LOCKED");
        }
        assertThat(send(T2, group, "cô nhắn").body()).isEqualTo("cô nhắn");
    }

    @Test
    void aSentLinkComesBackOnEveryRead() {
        String id = chat.openDirect(A, "t2").id();
        var link = JsonMapper.builder().build().createObjectNode().put("path", "/learn/1");

        MessageView sent = chat.send(A, id, "xem", null, link, "link");

        assertThat(sent.link()).isEqualTo(link);
        assertThat(chat.messages(T2, id, null, 30)).extracting(MessageView::link).containsExactly(link);
        assertThat(chat.list(T2, "DIRECT", null, 30).getFirst().lastMessage().link()).isEqualTo(link);
    }

    @Test
    void sendWithSameIdempotencyKeyReturnsSameMessage() {
        String id = chat.openDirect(A, "t2").id();
        MessageView first = chat.send(A, id, "  chào  ", null, null, "k1");
        MessageView again = chat.send(A, id, "chào", null, null, "k1");

        assertThat(again).isEqualTo(first);
        assertThat(first.body()).isEqualTo("chào");
        assertThat(count("chat_messages")).isEqualTo(1);
        assertThat(events).hasSize(1);
        String other = chat.openDirect(A, "t1").id();
        assertThatThrownBy(() -> chat.send(A, other, "x", null, null, "k1")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void sendAfterClassChangeIsReadOnly() {
        String id = chat.openDirect(A, "t2").id();
        String messageId = send(A, id, "trước").id();
        jdbc.update("update lms_students set academic_class_id = '9A2' where id = 's-a'");

        assertThatThrownBy(() -> send(A, id, "sau")).isInstanceOf(ForbiddenException.class).hasMessage("CHAT_READ_ONLY");
        assertThatThrownBy(() -> chat.setHeart(T2, messageId, true)).hasMessage("CHAT_READ_ONLY");
        assertThat(chat.messages(A, id, null, 30)).extracting(MessageView::body).containsExactly("trước");
        assertThat(chat.list(A, "DIRECT", null, 30)).singleElement().extracting(ConversationView::readOnly).isEqualTo(true);
    }

    @Test
    void blankBodyWithoutAttachmentRejected() {
        String id = chat.openDirect(A, "t2").id();
        assertThatThrownBy(() -> send(A, id, "  \n ")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> chat.send(A, id, "x", List.of("1", "2", "3", "4"), null, "k"))
                .isInstanceOf(BadRequestException.class);
        media("img", "t", "a", "committed", "image/png");
        assertThat(chat.send(A, id, null, List.of("img"), null, "k2").attachmentIds()).containsExactly("img");
    }

    @Test
    void sendRejectsAttachmentOfOtherUser() {
        String id = chat.openDirect(A, "t2").id();
        media("mine", "t", "a", "committed", "image/png");
        media("theirs", "t", "t2", "committed", "image/png");
        media("pending", "t", "a", "pending", "image/png");
        media("pdf", "t", "a", "committed", "application/pdf");
        media("foreign", "other", "a", "committed", "image/png");
        events.clear();

        for (String bad : new String[] {"theirs", "pending", "pdf", "foreign", "missing"}) {
            assertThatThrownBy(() -> chat.send(A, id, "x", List.of("mine", bad), null, "k-" + bad))
                    .as(bad).isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> chat.createSupport(A, "x", List.of(bad), null, "s-" + bad))
                    .as(bad).isInstanceOf(BadRequestException.class);
        }
        assertThat(count("chat_messages")).isZero();
        assertThat(count("chat_conversations")).isEqualTo(1);
        assertThat(events).isEmpty();
    }

    @Test
    void sentAttachmentsCarryUrlAndSizeInOrderWithoutDuplicates() {
        String id = chat.openDirect(A, "t2").id();
        media("two", "t", "a", "committed", "image/png");
        media("one", "t", "a", "committed", "image/jpeg");
        jdbc.update("update media_assets set width = 4, height = 3 where id = 'two'");

        MessageView sent = chat.send(A, id, null, List.of("two", "one", "two"), null, "k");

        assertThat(sent.attachmentIds()).containsExactly("two", "one");
        assertThat(sent.attachments()).containsExactly(
                new AttachmentView("two", "/blob/two", 4, 3), new AttachmentView("one", "/blob/one", null, null));
        assertThat(chat.messages(T2, id, null, 30)).extracting(MessageView::attachments).containsExactly(sent.attachments());
    }

    @Test
    void ownsUploadOnlyForTheUploaderInTheTenant() {
        media("up", "t", "a", "pending", "image/png");

        chat.requireOwnUpload(A, "up");
        assertThatThrownBy(() -> chat.requireOwnUpload(B, "up")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> chat.requireOwnUpload(new ChatActor("other", "a", false), "up"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void sendAcceptsImageDedupedFromAnotherUpload() {
        String id = chat.openDirect(A, "t2").id();
        media("shared", "t", "a", "committed", "image/png");

        presignDeduped(T2, "shared");
        presignDeduped(T2, "shared");
        presignDeduped(A, "shared");

        assertThat(chat.send(T2, id, null, List.of("shared"), null, "k").attachmentIds()).containsExactly("shared");
        assertThat(jdbc.queryForList("select user_id from chat_media_grants", String.class)).containsExactly("t2");
    }

    @Test
    void sendRejectsAnothersImageWithoutPresign() {
        String id = chat.openDirect(A, "t2").id();
        media("shared", "t", "a", "committed", "image/png");
        presignDeduped(C, "shared");

        assertThatThrownBy(() -> chat.send(T2, id, null, List.of("shared"), null, "k"))
                .isInstanceOf(BadRequestException.class);
    }

    /** The presign endpoint as LCMS answers it when the bytes already exist. */
    private static void presignDeduped(ChatActor actor, String mediaId) {
        LcmsOperations lcms = mock(LcmsOperations.class);
        MediaPresignRequest body = new MediaPresignRequest("a".repeat(64), "image/png", 10L, "x.png");
        when(lcms.presignMedia(actor.tenantId(), actor.userId(), body))
                .thenReturn(MediaPresignResponse.deduped(mediaId, "/blob/" + mediaId));
        ErgPrincipal principal = mock(ErgPrincipal.class);
        when(principal.userId()).thenReturn(actor.userId());
        when(principal.tenantId()).thenReturn(actor.tenantId());
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        try {
            new ElearningMediaController(lcms, new ChatOperations(chat, null, null, null, null))
                    .presign(body, new MockHttpServletRequest());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static void media(String id, String tenantId, String uploader, String status, String mimeType) {
        jdbc.update("insert into media_assets (id, created_at, updated_at, tenant_id, sha256, url, mime_type, status,"
                + " uploaded_by) values (?, now(), now(), ?, ?, ?, ?, ?, ?)",
                id, tenantId, id, "/blob/" + id, mimeType, status, uploader);
    }

    @Test
    void bodyOver4000Rejected() {
        String id = chat.openDirect(A, "t2").id();
        assertThatThrownBy(() -> send(A, id, "x".repeat(4001))).isInstanceOf(BadRequestException.class);
        assertThat(send(A, id, "x".repeat(4000)).body()).hasSize(4000);
    }

    @Test
    void twentyFirstMessageInAMinuteRejected() {
        String id = chat.openDirect(A, "t2").id();
        chat.send(A, id, "1", null, null, "first");
        for (int i = 2; i <= 20; i++) send(A, id, String.valueOf(i));

        assertThatThrownBy(() -> send(A, id, "21")).hasMessage("CHAT_RATE_LIMITED");
        assertThatThrownBy(() -> chat.createSupport(A, "lỗi", null, null, "s")).hasMessage("CHAT_RATE_LIMITED");
        assertThat(chat.send(A, id, "1", null, null, "first").body()).isEqualTo("1"); // a retry is not a new message
        assertThat(send(T2, id, "ok").body()).isEqualTo("ok");
    }

    @Test
    void unreadCountDropsAfterMarkRead() {
        String id = chat.openDirect(A, "t2").id();
        MessageView one = send(A, id, "1");
        MessageView two = send(A, id, "2");
        assertThat(unread(T2, id)).isEqualTo(2);
        assertThat(unread(A, id)).isZero();
        events.clear();

        chat.markRead(T2, id, one.id());
        assertThat(unread(T2, id)).isEqualTo(1);
        chat.markRead(T2, id, two.id());
        chat.markRead(T2, id, one.id()); // never moves backwards
        assertThat(unread(T2, id)).isZero();
        assertThat(events).containsExactly(new ChatMessageRead("t", id, "t2", one.id()),
                new ChatMessageRead("t", id, "t2", two.id()));
        assertThat(chat.list(T2, "DIRECT", null, 30).getFirst().participants()).filteredOn(p -> p.userId().equals("t2"))
                .extracting("lastReadMessageId").containsExactly(two.id());
        String other = chat.openDirect(T2, "b").id();
        assertThatThrownBy(() -> chat.markRead(T2, other, one.id())).isInstanceOf(ResourceNotFoundException.class);
    }

    /** Two messages of the same microsecond: the list shows the larger id, and a conversation without messages shows none. */
    @Test
    void theLastMessageOfATieIsTheLargerId() {
        String id = chat.openDirect(A, "t2").id();
        String one = send(A, id, "1").id();
        String two = send(A, id, "2").id();
        jdbc.update("update chat_messages set created_at = timestamptz '2026-12-30 08:00+07' where conversation_id = ?", id);
        String empty = chat.openDirect(A, "t1").id();

        assertThat(chat.list(A, "DIRECT", null, 30)).filteredOn(row -> row.id().equals(id)).singleElement()
                .satisfies(row -> assertThat(row.lastMessage().id()).isEqualTo(one.compareTo(two) > 0 ? one : two));
        assertThat(chat.list(A, "DIRECT", null, 30)).filteredOn(row -> row.id().equals(empty)).singleElement()
                .satisfies(row -> assertThat(row.lastMessage()).isNull());
    }

    @Test
    void messagesAndListPageBackwards() {
        String older = chat.openDirect(A, "t1").id();
        String id = chat.openDirect(A, "t2").id();
        send(A, id, "1");
        String second = send(T2, id, "2").id();
        send(A, id, "3");

        assertThat(chat.messages(A, id, null, 2)).extracting(MessageView::body).containsExactly("2", "3");
        assertThat(chat.messages(A, id, second, 2)).extracting(MessageView::body).containsExactly("1");
        List<ConversationView> page = chat.list(A, "DIRECT", null, 1);
        assertThat(page).extracting(ConversationView::id).containsExactly(id);
        assertThat(page.getFirst().lastMessage().body()).isEqualTo("3");
        assertThat(chat.list(A, "DIRECT", page.getFirst().lastMessageAt().toString(), 1))
                .extracting(ConversationView::id).containsExactly(older);
    }

    @Test
    void nonParticipantGetsNotFound() {
        String id = chat.openDirect(A, "t2").id();
        String messageId = send(A, id, "riêng").id();

        for (ChatActor stranger : List.of(C, IT, new ChatActor("other", "a", true))) {
            assertThatThrownBy(() -> chat.messages(stranger, id, null, 30)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> send(stranger, id, "x")).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> chat.markRead(stranger, id, messageId)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> chat.setHeart(stranger, messageId, true)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> chat.report(stranger, messageId, "x")).isInstanceOf(ResourceNotFoundException.class);
            assertThat(chat.list(stranger, null, null, 30)).isEmpty();
        }
    }

    @Test
    void staffReplyToSupportAssignsAndMovesToInProgress() {
        var context = JsonMapper.builder().build().createObjectNode().put("path", "/learn");
        ConversationView ticket = chat.createSupport(A, "Không nộp được bài", null, context, "s1");
        assertThat(chat.createSupport(A, "Không nộp được bài", null, context, "s1").id()).isEqualTo(ticket.id());
        assertThat(count("chat_conversations")).isEqualTo(1);
        assertThat(ticket.kind()).isEqualTo("SUPPORT");
        assertThat(ticket.participants()).extracting("role", "classLabel", "schoolName")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("STUDENT", "Lớp 9A1", "School"));
        assertThat(ticket.title()).isEqualTo("Hỗ trợ IT");
        assertThat(ticket.supportStatus()).isEqualTo("OPEN");
        assertThat(ticket.lastMessage().body()).isEqualTo("Không nộp được bài");
        assertThat(jdbc.queryForObject("select support_context ->> 'path' from chat_conversations", String.class))
                .isEqualTo("/learn");
        send(A, ticket.id(), "thêm");
        assertThat(chat.list(A, "SUPPORT", null, 30).getFirst().supportStatus()).isEqualTo("OPEN");

        events.clear();
        send(IT, ticket.id(), "Đang xem");
        send(IT, ticket.id(), "Vẫn đang xem");
        assertThat(events).filteredOn(ChatSupportStatusChanged.class::isInstance)
                .containsExactly(new ChatSupportStatusChanged("t", ticket.id(), "IN_PROGRESS", "a", "it"));

        ConversationView seen = chat.list(IT, "SUPPORT", null, 30).getFirst();
        assertThat(seen.supportStatus()).isEqualTo("IN_PROGRESS");
        assertThat(seen.assigneeUserId()).isEqualTo("it");
        assertThat(seen.title()).isEqualTo("Name a");
        assertThat(seen.participants()).filteredOn(p -> p.userId().equals("it")).extracting("role").containsExactly("STAFF");
    }

    @Test
    void revokedStaffLosesAccessToSupportThread() {
        String id = chat.createSupport(A, "lỗi", null, null, "s1").id();
        String messageId = chat.send(IT, id, "Đang xem", null, null, "r1").id();
        ChatActor revoked = new ChatActor("t", "it", false);

        assertThat(chat.list(revoked, null, null, 30)).isEmpty();
        assertThatThrownBy(() -> chat.messages(revoked, id, null, 30)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> send(revoked, id, "x")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> chat.send(revoked, id, "Đang xem", null, null, "r1"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> chat.markRead(revoked, id, messageId)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> chat.setHeart(revoked, messageId, true)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> chat.report(revoked, messageId, "x")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> chat.requireReadable(revoked, id)).isInstanceOf(ResourceNotFoundException.class);
        chat.requireReadable(IT, id);
        chat.requireReadable(A, id);
        assertThat(chat.list(IT, null, null, 30)).extracting(ConversationView::id).containsExactly(id);
    }

    @Test
    void heartToggleIsIdempotent() {
        String id = chat.openDirect(A, "t2").id();
        String messageId = send(A, id, "hay").id();
        events.clear();

        chat.setHeart(T2, messageId, true);
        MessageView hearted = chat.setHeart(T2, messageId, true);
        assertThat(hearted.heartCount()).isEqualTo(1);
        assertThat(hearted.heartedByMe()).isTrue();
        assertThat(chat.messages(A, id, null, 30).getFirst().heartedByMe()).isFalse();
        chat.setHeart(T2, messageId, false);
        assertThat(chat.setHeart(T2, messageId, false).heartCount()).isZero();
        assertThat(events).containsExactly(new ChatReactionChanged("t", id, messageId, "t2", 1, true, List.of(new ChatViews.ReactionView("\u2764\uFE0F", 1)), "\u2764\uFE0F"),
                new ChatReactionChanged("t", id, messageId, "t2", 0, false, List.of(), null));
    }

    @Test
    void reportRecordsOneOpenRowPerReporter() {
        String id = chat.openDirect(A, "t2").id();
        String messageId = send(A, id, "xấu").id();

        chat.report(T2, messageId, " nói tục ");
        chat.report(T2, messageId, "nói tục");

        assertThat(jdbc.queryForList("select reporter_id || ':' || reason from chat_message_reports", String.class))
                .containsExactly("t2:nói tục");
        assertThatThrownBy(() -> chat.report(T2, messageId, " ")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void sendPublishesChatMessageSentToOtherParticipantsOnly() {
        String id = chat.openDirect(A, "t2").id();
        MessageView sent = send(A, id, "chào");

        assertThat(events).containsExactly(new ChatMessageSent("t", id, sent, List.of("t2")));
    }

    /** A private chat of two students, made before they were stopped from messaging each other. */
    private static String oldPeerChat() {
        jdbc.update("insert into chat_conversations (tenant_id, id, kind, academic_class_id, direct_key, created_by)"
                + " values ('t', 'peers', 'DIRECT', '9A1', 'a:b', 'a')");
        jdbc.update("insert into chat_participants (tenant_id, conversation_id, user_id, role)"
                + " values ('t', 'peers', 'a', 'STUDENT'), ('t', 'peers', 'b', 'STUDENT')");
        return "peers";
    }

    private static MessageView send(ChatActor actor, String conversationId, String body) {
        return chat.send(actor, conversationId, body, null, null, UUID.randomUUID().toString());
    }

    private static int unread(ChatActor actor, String conversationId) {
        return chat.list(actor, null, null, 30).stream().filter(c -> c.id().equals(conversationId))
                .findFirst().orElseThrow().unreadCount();
    }

    @Test
    void lockClosesChatBetweenStudentsButNotWithTeachersOrIt() {
        ChatPeerLocks locks = new ChatPeerLocks(jdbc, event -> { });
        ChatActor teacher = new ChatActor("t", "t1", false);
        String withTeacher = chat.openDirect(A, "t1").id();
        String group = chat.createGroup(teacher, "Nhóm Toán", List.of("a", "b")).id();
        String room = chat.list(A, "ROOM", null, 0).getFirst().id();
        MessageView hello = send(A, room, "chào");

        locks.set(teacher, false, "CLASS", "9A1", true);

        for (String closed : new String[] {group, room}) {
            assertThatThrownBy(() -> send(A, closed, "x")).isInstanceOf(ForbiddenException.class).hasMessage("CHAT_LOCKED");
        }
        assertThatThrownBy(() -> chat.react(B, hello.id(), "\uD83D\uDC4D")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> chat.openDirect(A, "b")).isInstanceOf(ForbiddenException.class);
        assertThat(chat.list(A, null, null, 0)).filteredOn(ConversationView::peerLocked).extracting(ConversationView::id)
                .containsExactlyInAnyOrder(group, room);
        assertThat(chat.contacts(A)).extracting(ChatContact::userId).containsExactlyInAnyOrder("t1", "t2");
        send(A, withTeacher, "thưa cô");
        send(teacher, withTeacher, "cô đây");
        send(teacher, group, "cả nhóm chú ý");
        chat.createSupport(A, "lỗi", null, null, "lock-support");

        locks.set(teacher, false, "CLASS", "9A1", false);
        send(A, group, "mở lại rồi");
        send(A, room, "cả lớp ơi");
    }

    @Test
    void teachersLockOnlyTheirClassesAndCannotOpenAnAdminLock() {
        ChatPeerLocks locks = new ChatPeerLocks(jdbc, event -> { });
        ChatActor teacher = new ChatActor("t", "t1", false);
        String room = chat.list(A, "ROOM", null, 0).getFirst().id();

        for (String[] refused : new String[][] {{"CLASS", "9A2"}, {"SCHOOL", "school"}, {"TENANT", null}}) {
            assertThatThrownBy(() -> locks.set(teacher, false, refused[0], refused[1], true))
                    .isInstanceOf(ForbiddenException.class);
        }
        assertThatThrownBy(() -> locks.set(A, false, "CLASS", "9A1", true)).isInstanceOf(ForbiddenException.class);

        for (String[] wide : new String[][] {{"SCHOOL", "school"}, {"TENANT", null}}) {
            locks.set(IT, true, wide[0], wide[1], true);
            locks.set(teacher, false, "CLASS", "9A1", false);
            assertThatThrownBy(() -> send(A, room, "x")).isInstanceOf(ForbiddenException.class);
            assertThat(locks.ofTeacher(teacher)).singleElement().satisfies(row -> {
                assertThat(row.scopeId()).isEqualTo("9A1");
                assertThat(row.locked()).isFalse();
                assertThat(row.lockedAbove()).isEqualTo(wide[0]);
            });
            locks.set(IT, true, wide[0], wide[1], false);
        }
        send(A, room, "được rồi");
        locks.set(IT, true, "SCHOOL", "school", true);
        locks.set(IT, true, "CLASS", "9A2", true);
        assertThat(locks.ofAdmin(IT)).extracting(row -> row.scope() + ":" + row.locked())
                .containsExactly("TENANT:false", "SCHOOL:true", "CLASS:true");
    }

    @Test
    void groupIsMadeFromContactsManagedByItsOwnerAndHandedOverWhenTheyLeave() {
        ChatActor t1 = new ChatActor("t", "t1", false);
        assertThatThrownBy(() -> chat.createGroup(t1, "Nhóm", List.of("b"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> chat.createGroup(t1, "Nhóm", List.of("b", "c"))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> chat.createGroup(t1, " ", List.of("a", "b"))).isInstanceOf(BadRequestException.class);

        ConversationView group = chat.createGroup(t1, " Nhóm Toán ", List.of("b", "a", "t1"));
        String id = group.id();
        assertThat(group.kind()).isEqualTo("GROUP");
        assertThat(group.title()).isEqualTo("Nhóm Toán");
        assertThat(group.ownerUserId()).isEqualTo("t1");
        assertThat(group.readOnly()).isFalse();
        assertThat(group.participants()).extracting(p -> p.userId() + ":" + p.role())
                .containsExactlyInAnyOrder("a:STUDENT", "b:STUDENT", "t1:TEACHER");

        send(B, id, "chào nhóm");
        assertThat(chat.list(t1, "GROUP", null, 30)).singleElement().extracting(ConversationView::unreadCount).isEqualTo(1);
        assertThatThrownBy(() -> chat.updateGroup(B, id, "Tên khác", null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> chat.updateGroup(t1, id, null, List.of("c"), null)).isInstanceOf(ForbiddenException.class);

        ConversationView renamed = chat.updateGroup(t1, id, "Tên mới", null, List.of("b"));
        assertThat(renamed.title()).isEqualTo("Tên mới");
        assertThat(renamed.participants()).extracting(p -> p.userId()).containsExactlyInAnyOrder("a", "t1");
        assertThatThrownBy(() -> send(B, id, "x")).isInstanceOf(ResourceNotFoundException.class);
        assertThat(chat.updateGroup(t1, id, null, List.of("b"), null).participants()).hasSize(3);

        jdbc.update("insert into chat_participants (tenant_id, conversation_id, user_id, role) values ('t', ?, 't2', 'TEACHER')", id);
        assertThat(chat.updateGroup(t1, id, null, null, List.of("t1"))).as("the owner left").isNull();
        assertThat(chat.list(T2, "GROUP", null, 30)).singleElement().extracting(ConversationView::ownerUserId)
                .as("a teacher in the group takes it over").isEqualTo("t2");
        chat.updateGroup(A, id, null, null, List.of("a"));
        chat.updateGroup(B, id, null, null, List.of("b"));
        chat.updateGroup(T2, id, null, null, List.of("t2"));
        assertThat(jdbc.queryForObject("select count(*) from chat_conversations where kind = 'GROUP'", Integer.class))
                .as("the last one out deletes the group").isZero();
    }

    @Test
    void classRoomHoldsWhoeverIsInTheClassNow() {
        ConversationView room = chat.list(A, "ROOM", null, 30).getFirst();
        assertThat(room.kind()).isEqualTo("ROOM");
        assertThat(room.title()).isEqualTo("Lớp 9A1");
        assertThat(room.ownerUserId()).isNull();
        assertThat(chat.list(B, "ROOM", null, 30)).singleElement().extracting(ConversationView::id).isEqualTo(room.id());
        assertThat(chat.list(A, "ROOM", null, 30)).as("listing again makes no second room").hasSize(1);
        assertThat(room.participants()).as("made with the class already in it").extracting("userId").contains("a", "b");
        String direct = chat.openDirect(A, "t2").id();
        assertThat(chat.list(A, null, null, 30).getFirst().id()).as("an empty room stays below real conversations")
                .isEqualTo(direct);

        send(A, room.id(), "cả lớp ơi");
        assertThat(chat.unreadCount(B)).isEqualTo(1);
        assertThat(chat.list(C, "ROOM", null, 30)).as("another class has its own room, or none without classmates")
                .noneMatch(other -> other.id().equals(room.id()));

        jdbc.update("update lms_students set academic_class_id = '9A2' where id = 's-b'");
        assertThat(chat.list(B, "ROOM", null, 30)).as("B moved to 9A2").noneMatch(other -> other.id().equals(room.id()));
        assertThatThrownBy(() -> chat.messages(B, room.id(), null, 30)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rememberedClassListOnlySkipsTheSyncAndNeverDecidesWhoJoins() {
        var caches = new org.springframework.cache.concurrent.ConcurrentMapCacheManager(ChatAccessPolicy.ROOM_PEOPLE_CACHE);
        ChatService cached = new ChatService(jdbc, new ChatAccessPolicy(jdbc, identities, caches), identities, events::add,
                JsonMapper.builder().build());
        String room9a1 = cached.list(B, "ROOM", null, 30).getFirst().id();
        assertThat(cached.list(B, "ROOM", null, 30)).singleElement().extracting(ConversationView::id).isEqualTo(room9a1);

        jdbc.update("update lms_students set academic_class_id = '9A2' where id = 's-b'");
        assertThat(cached.list(B, "ROOM", null, 30)).as("the move shows once the remembered list is gone")
                .extracting(ConversationView::id).containsExactly(room9a1);
        caches.getCache(ChatAccessPolicy.ROOM_PEOPLE_CACHE).clear();
        List<ConversationView> moved = cached.list(B, "ROOM", null, 30);
        assertThat(moved).extracting(ConversationView::id).doesNotContain(room9a1);

        // The remembered list still says 9A2 while B is back in 9A1 and in no room: B joins by the database, not by the list.
        jdbc.update("update lms_students set academic_class_id = '9A1' where id = 's-b'");
        jdbc.update("delete from chat_participants where user_id = 'b'");
        assertThat(cached.list(B, "ROOM", null, 30)).extracting(ConversationView::id).containsExactly(room9a1);
    }

    @Test
    void reactionIsOnePerUserAndCanChangeOrGo() {
        String thumb = "\uD83D\uDC4D";
        String joy = "\uD83D\uDE02";
        String heart = "\u2764\uFE0F";
        String id = chat.openDirect(A, "t2").id();
        String messageId = send(A, id, "hay quá").id();
        events.clear();

        MessageView reacted = chat.react(T2, messageId, thumb);
        assertThat(reacted.myReaction()).isEqualTo(thumb);
        assertThat(reacted.reactions()).extracting(r -> r.emoji() + r.count()).containsExactly(thumb + 1);
        chat.react(T2, messageId, thumb);
        assertThat(events).as("the same reaction again changes nothing").hasSize(1);

        chat.setHeart(A, messageId, true);
        MessageView changed = chat.react(T2, messageId, joy);
        assertThat(changed.heartCount()).isEqualTo(2);
        assertThat(changed.myReaction()).isEqualTo(joy);
        assertThat(changed.reactions()).extracting(r -> r.emoji() + r.count()).containsExactlyInAnyOrder(joy + 1, heart + 1);
        assertThat(chat.messages(A, id, null, 30).getFirst().myReaction()).isEqualTo(heart);

        MessageView removed = chat.react(T2, messageId, " ");
        assertThat(removed.myReaction()).isNull();
        assertThat(removed.heartCount()).isEqualTo(1);
        assertThatThrownBy(() -> chat.react(T2, messageId, "x")).isInstanceOf(BadRequestException.class);
    }

    private static int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
