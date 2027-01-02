package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionCommentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionModerationClassResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionPostResponse;
import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.elearning.internal.engagement.StudentDiscussionModerationService.Moderator;
import com.erg.ergspringboot.elearning.internal.engagement.StudentEngagementService.FeedScope;
import com.erg.ergspringboot.elearning.internal.engagement.StudentEngagementService.ReplyCommand;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.erg.ergspringboot.lms.persistence.projection.ClassOptionProjection;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V137 two-level comments, root-normalised replies, hidden filtering for students and moderator class scope. */
@Testcontainers(disabledWithoutDocker = true)
class StudentDiscussionModerationIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_discussion")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    private static final String STUDENT_USER = "usr_discussion_student";
    private static final String TEACHER_USER = "usr_discussion_teacher";

    private static JdbcTemplate jdbc;
    private static String tenantId;
    private static String classId;

    private final LmsStudentIdentityLookup identities = mock(LmsStudentIdentityLookup.class);
    private final ClassroomRepository classrooms = mock(ClassroomRepository.class);

    @BeforeAll
    static void migrateWithLegacyThirdLevelComments() {
        flyway().target(MigrationVersion.fromVersion("136")).load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        Map<String, Object> academicClass = jdbc.queryForMap("select id, tenant_id from academic_classes order by id limit 1");
        classId = (String) academicClass.get("id");
        tenantId = (String) academicClass.get("tenant_id");
        insertPost("post-legacy");
        insertComment("c-root", "post-legacy", null);
        insertComment("c-reply", "post-legacy", "c-root");
        insertComment("c-level3", "post-legacy", "c-reply");
        insertComment("c-level4", "post-legacy", "c-level3");
        flyway().load().migrate();
    }

    @Test
    void migrationAttachesDeeperCommentsToTheirRootComment() {
        assertThat(parentOf("c-root")).isNull();
        assertThat(parentOf("c-reply")).isEqualTo("c-root");
        assertThat(parentOf("c-level3")).isEqualTo("c-root");
        assertThat(parentOf("c-level4")).isEqualTo("c-root");
    }

    @Test
    void replyToAReplyAttachesToTheRootComment() {
        insertPost("post-reply");
        insertComment("r-root", "post-reply", null);
        insertComment("r-child", "post-reply", "r-root");

        StudentDiscussionCommentResponse reply = studentService().reply(new ReplyCommand(
                tenantId, STUDENT_USER, "reply-to-child", "post-reply", "r-child", "Đồng ý", List.of()));

        assertThat(reply.parentId()).isEqualTo("r-root");
        assertThat(parentOf(reply.id())).isEqualTo("r-root");
    }

    @Test
    void hiddenItemsLeaveTheStudentFeedButStayFlaggedForModerators() {
        insertPost("post-hide");
        insertComment("h-root", "post-hide", null);
        insertComment("h-child", "post-hide", "h-root");
        insertPost("post-hidden");
        StudentDiscussionModerationService moderation = moderationService();
        Moderator admin = new Moderator(tenantId, "usr_admin", true);
        long before = studentFeed().size();

        moderation.setHidden(admin, "COMMENT", "h-root", true);
        moderation.setHidden(admin, "POST", "post-hidden", true);

        List<StudentDiscussionPostResponse> studentPosts = studentFeed();
        assertThat(post(studentPosts, "post-hide").comments()).isEmpty();
        assertThat(studentPosts).extracting(StudentDiscussionPostResponse::id).doesNotContain("post-hidden");
        assertThat(studentPosts).hasSize((int) before - 1);
        assertThat(studentService().feed(new FeedScope(tenantId, STUDENT_USER, 0, 50)).totalItems()).isEqualTo(before - 1);
        assertThatThrownBy(() -> studentService().reply(new ReplyCommand(
                tenantId, STUDENT_USER, "reply-hidden", "post-hide", "h-child", "x", List.of())))
                .hasMessageContaining("Parent comment was not found");

        List<StudentDiscussionPostResponse> moderatorPosts = moderation.feed(admin, classId, 0, 50).items();
        StudentDiscussionCommentResponse hiddenRoot = post(moderatorPosts, "post-hide").comments().getFirst();
        assertThat(hiddenRoot.hidden()).isTrue();
        assertThat(hiddenRoot.replies()).extracting(StudentDiscussionCommentResponse::id).containsExactly("h-child");
        assertThat(post(moderatorPosts, "post-hidden").hidden()).isTrue();

        moderation.setHidden(admin, "COMMENT", "h-root", false);
        assertThat(post(studentFeed(), "post-hide").comments()).hasSize(1);
    }

    @Test
    void feedLoadsOnlyTheNewestTwentyCommentsAndTwentyRepliesPerPost() {
        insertPost("post-many");
        for (int i = 0; i < 25; i++) insertComment("m-root-" + i, "post-many", null);
        for (int i = 0; i < 25; i++) insertComment("m-reply-" + i, "post-many", "m-root-24");

        StudentDiscussionPostResponse many = post(studentFeed(), "post-many");

        assertThat(many.comments()).hasSize(20);
        assertThat(many.comments().getLast().id()).isEqualTo("m-root-24");
        assertThat(many.comments().getLast().replies()).hasSize(20);
    }

    @Test
    void feedReportsCommentTotalsAndWhetherMoreCommentsExist() {
        insertPost("post-counts");
        for (int i = 0; i < 25; i++) insertComment("k-root-" + i, "post-counts", null);
        for (int i = 0; i < 25; i++) insertComment("k-reply-" + i, "post-counts", "k-root-24");
        for (int i = 0; i < 3; i++) insertComment("k-old-reply-" + i, "post-counts", "k-root-0"); // outside the embedded window

        StudentDiscussionPostResponse post = post(studentFeed(), "post-counts");

        assertThat(post.commentCount()).isEqualTo(53);
        assertThat(post.hasMoreComments()).isTrue();
        StudentDiscussionCommentResponse newest = post.comments().getLast();
        assertThat(newest.replyCount()).isEqualTo(25);
        assertThat(newest.hasMoreReplies()).isTrue();
        assertThat(post.comments().getFirst().replyCount()).isZero();
        assertThat(post.comments().getFirst().hasMoreReplies()).isFalse();

        // A hidden comment and the replies under it stop counting for students, but not for moderators.
        StudentDiscussionModerationService moderation = moderationService();
        Moderator admin = new Moderator(tenantId, "usr_admin", true);
        moderation.setHidden(admin, "COMMENT", "k-root-24", true);
        assertThat(post(studentFeed(), "post-counts").commentCount()).isEqualTo(24 + 3);
        assertThat(post(moderation.feed(admin, classId, 0, 50).items(), "post-counts").commentCount()).isEqualTo(53);
    }

    @Test
    void discussionCommentsPagesTopLevelCommentsAndRepliesNewestWindowFirst() {
        insertPost("post-paging");
        for (int i = 0; i < 25; i++) insertComment("p-root-" + i, "post-paging", null);
        for (int i = 0; i < 25; i++) insertComment("p-reply-" + i, "post-paging", "p-root-24");
        StudentEngagementService student = studentService();

        var first = student.comments(new StudentEngagementService.CommentsScope(tenantId, STUDENT_USER, "post-paging", null, 0, 20));
        var second = student.comments(new StudentEngagementService.CommentsScope(tenantId, STUDENT_USER, "post-paging", null, 1, 20));

        assertThat(first.totalItems()).isEqualTo(25);
        assertThat(first.hasNext()).isTrue();
        assertThat(first.items()).hasSize(20);
        assertThat(first.items().getLast().id()).isEqualTo("p-root-24"); // page 0 is the window the feed embeds
        assertThat(first.items().getLast().replies()).hasSize(20);
        assertThat(first.items().getLast().hasMoreReplies()).isTrue();
        assertThat(second.items()).extracting(StudentDiscussionCommentResponse::id)
                .containsExactly("p-root-0", "p-root-1", "p-root-2", "p-root-3", "p-root-4");
        assertThat(second.hasNext()).isFalse();

        var replies = student.comments(new StudentEngagementService.CommentsScope(tenantId, STUDENT_USER, "post-paging", "p-root-24", 1, 20));
        assertThat(replies.items()).hasSize(5);
        assertThat(replies.totalItems()).isEqualTo(25);
        assertThat(student.comments(new StudentEngagementService.CommentsScope(tenantId, STUDENT_USER, "post-paging", null, 0, 500)).size())
                .isEqualTo(50);
    }

    @Test
    void discussionCommentsRefusesUnknownHiddenPostsAndNonRootParents() {
        insertPost("post-auth");
        insertComment("a-root", "post-auth", null);
        insertComment("a-reply", "post-auth", "a-root");
        StudentEngagementService student = studentService();

        assertThatThrownBy(() -> student.comments(new StudentEngagementService.CommentsScope(
                tenantId, STUDENT_USER, "post-missing", null, 0, 20))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> student.comments(new StudentEngagementService.CommentsScope(
                tenantId, STUDENT_USER, "post-auth", "a-reply", 0, 20))).isInstanceOf(ResourceNotFoundException.class);

        moderationService().setHidden(new Moderator(tenantId, "usr_admin", true), "POST", "post-auth", true);
        assertThatThrownBy(() -> student.comments(new StudentEngagementService.CommentsScope(
                tenantId, STUDENT_USER, "post-auth", null, 0, 20))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void teacherModeratesOnlyClassesTheyTeach() {
        insertPost("post-scope");
        insertComment("s-root", "post-scope", null);
        insertComment("s-child", "post-scope", "s-root");
        Moderator teacher = new Moderator(tenantId, TEACHER_USER, false);
        StudentDiscussionModerationService moderation = moderationService();

        when(classrooms.findTeacherClassOptions(tenantId, TEACHER_USER)).thenReturn(List.of());
        assertThatThrownBy(() -> moderation.feed(teacher, classId, 0, 20)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> moderation.delete(teacher, "COMMENT", "s-root")).isInstanceOf(ForbiddenException.class);

        when(classrooms.findTeacherClassOptions(tenantId, TEACHER_USER))
                .thenReturn(List.of(new ClassOptionProjection(classId, null, "Lớp", null, null, "ACTIVE")));
        assertThat(moderation.classes(teacher)).extracting(StudentDiscussionModerationClassResponse::id).containsExactly(classId);
        int posts = moderation.classes(teacher).getFirst().postCount();
        moderation.setHidden(teacher, "COMMENT", "s-child", true);
        insertPost("post-second");
        assertThat(moderation.classes(teacher).getFirst()).satisfies(row -> {
            assertThat(row.postCount()).isEqualTo(posts + 1);
            assertThat(row.hiddenCount()).isPositive();
        });
        moderation.setHidden(teacher, "COMMENT", "s-child", false);
        moderation.delete(teacher, "COMMENT", "s-root");

        // A student's comment is soft deleted: the row and its reply stay, everyone sees the placeholder instead of the text.
        assertThat(jdbc.queryForObject("select deleted_by from student_discussion_comments where id = 's-root'", String.class))
                .isEqualTo(TEACHER_USER);
        StudentDiscussionCommentResponse forStudent = post(studentFeed(), "post-scope").comments().getFirst();
        assertThat(forStudent.deleted()).isTrue();
        assertThat(forStudent.content()).isNull();
        assertThat(forStudent.replies()).extracting(StudentDiscussionCommentResponse::id).containsExactly("s-child");
        assertThat(moderation.feed(teacher, classId, 0, 50).items().stream()
                .filter(p -> p.id().equals("post-scope")).findFirst().orElseThrow().comments().getFirst().deleted()).isTrue();
        assertThatThrownBy(() -> studentService().reply(new ReplyCommand(
                tenantId, STUDENT_USER, "reply-deleted", "post-scope", "s-root", "x", List.of())))
                .hasMessageContaining("Parent comment was not found");
    }

    @Test
    void teacherRepliesInClassesTheyTeachAndDeletesTheirOwnReplyOutright() {
        insertPost("post-teacher");
        insertComment("t-root", "post-teacher", null);
        insertComment("t-child", "post-teacher", "t-root");
        Moderator teacher = new Moderator(tenantId, TEACHER_USER, false);
        StudentDiscussionModerationService moderation = moderationService();

        when(classrooms.findTeacherClassOptions(tenantId, TEACHER_USER)).thenReturn(List.of());
        assertThatThrownBy(() -> moderation.requirePostClass(teacher, "post-teacher")).isInstanceOf(ForbiddenException.class);

        when(classrooms.findTeacherClassOptions(tenantId, TEACHER_USER))
                .thenReturn(List.of(new ClassOptionProjection(classId, null, "Lớp", null, null, "ACTIVE")));
        String postClass = moderation.requirePostClass(teacher, "post-teacher");
        ReplyCommand command = new ReplyCommand(tenantId, TEACHER_USER, "teacher-reply", "post-teacher", "t-child", "Cô trả lời", List.of());
        StudentDiscussionCommentResponse reply = studentService().replyInClass(command, postClass);

        assertThat(postClass).isEqualTo(classId);
        assertThat(reply.parentId()).isEqualTo("t-root");
        assertThat(reply.authorId()).isEqualTo(TEACHER_USER);
        assertThat(studentService().replyInClass(command, postClass).id()).isEqualTo(reply.id());
        assertThat(post(studentFeed(), "post-teacher").comments().getFirst().replies())
                .extracting(StudentDiscussionCommentResponse::id).contains(reply.id());

        moderation.delete(teacher, "COMMENT", reply.id());
        assertThat(jdbc.queryForObject("select count(*) from student_discussion_comments where id = ?", Integer.class, reply.id())).isZero();
    }

    @Test
    void moderationCommentsIncludeHiddenItemsAndFollowTheModeratorClassScope() {
        insertPost("post-modpage");
        for (int i = 0; i < 25; i++) insertComment("g-root-" + i, "post-modpage", null);
        for (int i = 0; i < 3; i++) insertComment("g-reply-" + i, "post-modpage", "g-root-0");
        StudentDiscussionModerationService moderation = moderationService();
        Moderator admin = new Moderator(tenantId, "usr_admin", true);
        moderation.setHidden(admin, "COMMENT", "g-root-0", true);

        var first = moderation.comments(admin, "post-modpage", null, 0, 500);
        var second = moderation.comments(admin, "post-modpage", null, 1, 20);
        assertThat(first.size()).isEqualTo(50);
        assertThat(first.totalItems()).isEqualTo(25); // the hidden comment still counts for moderators
        assertThat(second.items()).extracting(StudentDiscussionCommentResponse::id).contains("g-root-0");
        assertThat(second.items().getFirst().hidden()).isTrue();
        assertThat(second.items().getFirst().replyCount()).isEqualTo(3);
        assertThat(moderation.comments(admin, "post-modpage", "g-root-0", 0, 2).hasNext()).isTrue();
        assertThat(moderation.comments(admin, "post-modpage", "g-root-0", 0, 0).size()).isEqualTo(1);
        assertThat(studentService().comments(new StudentEngagementService.CommentsScope(
                tenantId, STUDENT_USER, "post-modpage", null, 0, 50)).totalItems()).isEqualTo(24);

        Moderator teacher = new Moderator(tenantId, TEACHER_USER, false);
        when(classrooms.findTeacherClassOptions(tenantId, TEACHER_USER))
                .thenReturn(List.of(new ClassOptionProjection("other-class", null, "Lớp khác", null, null, "ACTIVE")));
        assertThatThrownBy(() -> moderation.comments(teacher, "post-modpage", null, 0, 20))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> moderation.comments(admin, "post-missing", null, 0, 20))
                .isInstanceOf(ResourceNotFoundException.class);
        when(classrooms.findTeacherClassOptions(tenantId, TEACHER_USER))
                .thenReturn(List.of(new ClassOptionProjection(classId, null, "Lớp", null, null, "ACTIVE")));
        assertThat(moderation.comments(teacher, "post-modpage", null, 0, 20).totalItems()).isEqualTo(25);
    }

    private List<StudentDiscussionPostResponse> studentFeed() {
        return studentService().feed(new FeedScope(tenantId, STUDENT_USER, 0, 50)).items();
    }

    @Test
    void teacherOpensAThreadAndProfanityIsHiddenForStudentsWithANoticeToTheAuthor() {
        jdbc.update("""
                insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)
                values (?, ?, 'discussion-student@example.test', 'Học viên', 'ACTIVE', now(), now()) on conflict do nothing
                """, STUDENT_USER, tenantId);
        jdbc.update("""
                insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, full_name, auth_user_id, status)
                values ('student-discussion', now(), now(), ?, ?, 'Học viên', ?, 'ENROLLED') on conflict do nothing
                """, tenantId, classId, STUDENT_USER);
        List<Object> notices = new java.util.ArrayList<>();
        when(identities.byAuthUser(tenantId, STUDENT_USER)).thenReturn(
                new StudentIdentity("student-discussion", STUDENT_USER, classId, null, null, "ENROLLED"));
        StudentEngagementService service = new StudentEngagementService(identities, jdbc, notices::add, feeds());

        StudentDiscussionPostResponse question = service.createInClass(new StudentEngagementService.CreateDiscussionCommand(
                tenantId, TEACHER_USER, "teacher-thread", "Câu hỏi của cô", "Các em làm bài 3 nhé", null, List.of()), classId);
        assertThat(question.authorIsTeacher()).isTrue();
        assertThat(question.hidden()).isFalse();
        assertThat(question.latestActivityAt()).isNotNull();

        StudentDiscussionCommentResponse rude = service.reply(new ReplyCommand(
                tenantId, STUDENT_USER, "rude-reply", question.id(), null, "đ.m khó quá", List.of()));
        assertThat(rude.hidden()).isTrue();
        assertThat(rude.authorIsTeacher()).isFalse();
        assertThat(notices).singleElement().satisfies(notice -> {
            var hidden = (com.erg.ergspringboot.elearning.ElearningNotice) notice;
            assertThat(hidden.eventType()).isEqualTo("DISCUSSION_HIDDEN");
            assertThat(hidden.recipientUserIds()).containsExactly(STUDENT_USER);
            assertThat(hidden.title() + hidden.preview()).doesNotContain("đ.m");
        });
        assertThat(post(studentFeed(), question.id()).comments()).isEmpty();
        assertThat(service.createDiscussion(new StudentEngagementService.CreateDiscussionCommand(
                tenantId, STUDENT_USER, "rude-post", "Hỏi bài", "bài này vcl", null, List.of())).hidden()).isTrue();
    }

    private StudentEngagementService studentService() {
        when(identities.byAuthUser(tenantId, STUDENT_USER)).thenReturn(
                new StudentIdentity("student-discussion", STUDENT_USER, classId, null, null, "ENROLLED"));
        return new StudentEngagementService(identities, jdbc, event -> { }, feeds());
    }

    private StudentDiscussionFeedCache feeds() {
        return new StudentDiscussionFeedCache(jdbc, mock(LmsReadCacheInvalidator.class));
    }

    private StudentDiscussionModerationService moderationService() {
        return new StudentDiscussionModerationService(classrooms, jdbc, feeds());
    }

    private static StudentDiscussionPostResponse post(List<StudentDiscussionPostResponse> posts, String id) {
        return posts.stream().filter(post -> post.id().equals(id)).findFirst().orElseThrow();
    }

    private static String parentOf(String commentId) {
        return jdbc.queryForObject("select parent_id from student_discussion_comments where id = ?", String.class, commentId);
    }

    private static void insertPost(String id) {
        jdbc.update("""
                insert into student_discussion_threads (id, tenant_id, academic_class_id, title, content, author_id,
                  idempotency_key, latest_activity_at, created_at, updated_at)
                values (?, ?, ?, 'Tiêu đề', 'Nội dung', ?, ?, now(), now(), now())
                """, id, tenantId, classId, STUDENT_USER, id);
    }

    private static void insertComment(String id, String postId, String parentId) {
        jdbc.update("""
                insert into student_discussion_comments (id, tenant_id, post_id, parent_id, author_id, content,
                  idempotency_key, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'Bình luận', ?, clock_timestamp(), clock_timestamp())
                """, id, tenantId, postId, parentId, STUDENT_USER, id);
    }

    private static FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK);
    }
}
