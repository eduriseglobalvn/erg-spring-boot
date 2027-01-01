package com.erg.ergspringboot.controller.elearning.graphql;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.AnnouncementReadResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.AssignmentXpPreviewResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeCatalogResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeTopicResponse;
import com.erg.ergspringboot.curriculum.authorization.CurriculumManage;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassLeaderboardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassRankStudentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpChangeResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.LeaderboardClassResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankResetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankSettingsResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankHistoryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionCommentPageResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionCommentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionFeedResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionModerationClassResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionModerationResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionPostResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionReactionResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.MyFramesResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.QuestionThreadResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.MyTierResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankBoardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankHistoryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.TierTableRowResponse;
import com.erg.ergspringboot.elearning.ElearningOperations;
import com.erg.ergspringboot.elearning.StudentQuestionThreadOperations;
import com.erg.ergspringboot.elearning.StudentTierOperations;
import com.erg.ergspringboot.elearning.api.ElearningCommands.CreateDiscussionCommand;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DiscussionCommentsQuery;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DiscussionFeedQuery;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DiscussionModerator;
import com.erg.ergspringboot.elearning.api.ElearningCommands.LeaderboardManager;
import com.erg.ergspringboot.elearning.api.ElearningCommands.MarkAnnouncementReadCommand;
import com.erg.ergspringboot.elearning.api.ElearningCommands.ReplyCommand;
import com.erg.ergspringboot.elearning.api.ElearningCommands.SetReactionCommand;
import com.erg.ergspringboot.elearning.authorization.ElearningAnnouncementReadSelf;
import com.erg.ergspringboot.elearning.authorization.ElearningDashboardRead;
import com.erg.ergspringboot.elearning.authorization.ElearningDiscussionModerate;
import com.erg.ergspringboot.elearning.authorization.ElearningDiscussionWriteSelf;
import com.erg.ergspringboot.elearning.authorization.ElearningLeaderboardManage;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

@Controller
public class StudentEngagementGraphQlController {

    private static final int MAX_TOPICS_PER_TOGGLE = 5_000;

    private final ElearningOperations service;
    private final StudentTierOperations tiers;
    private final StudentQuestionThreadOperations questionThreads;
    private final GraphQlAccessSupport accessSupport;

    public StudentEngagementGraphQlController(ElearningOperations service, StudentTierOperations tiers,
                                              StudentQuestionThreadOperations questionThreads, GraphQlAccessSupport accessSupport) {
        this.service = service;
        this.tiers = tiers;
        this.questionThreads = questionThreads;
        this.accessSupport = accessSupport;
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "discussionFeed")
    @ElearningDashboardRead
    public StudentDiscussionFeedResponse discussionFeed(@Argument StudentDiscussionFeedInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        StudentDiscussionFeedInput safe = input == null ? new StudentDiscussionFeedInput(null, 0, 20, null, null) : input;
        return service.discussionFeed(new DiscussionFeedQuery(
                accessSupport.verifiedTenantId(principal, safe.tenantId()), principal.userId(),
                safe.page() == null ? 0 : safe.page(), safe.size() == null ? 20 : safe.size(), safe.filter(), safe.subject()
        ));
    }

    /** Pages the comments of a post of the viewer's class; {@code parentId} pages the replies of one top-level comment. */
    @SchemaMapping(typeName = "ElearningQuery", field = "discussionComments")
    @ElearningDashboardRead
    public StudentDiscussionCommentPageResponse discussionComments(@Argument String postId, @Argument String parentId,
                                                                  @Argument Integer page, @Argument Integer size,
                                                                  @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return service.discussionComments(new DiscussionCommentsQuery(accessSupport.verifiedTenantId(principal, tenantId),
                principal.userId(), postId, parentId, page == null ? 0 : page, size == null ? 20 : size));
    }

    @MutationMapping
    @ElearningDiscussionWriteSelf
    public StudentDiscussionPostResponse createStudentDiscussion(@Argument CreateStudentDiscussionInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.discussion.write_self");
        String tenantId = accessSupport.verifiedTenantId(principal, input.tenantId());
        StudentDiscussionPostResponse post = service.createDiscussion(new CreateDiscussionCommand(
                tenantId, principal.userId(), input.idempotencyKey(),
                input.title(), input.content(), input.assignmentId(), safe(input.attachmentIds()), input.subject()
        ));
        service.notifyMentioned(tenantId, principal.userId(), post.id(), post.id(), input.mentionUserIds());
        return post;
    }

    @MutationMapping
    @ElearningDiscussionWriteSelf
    public StudentDiscussionCommentResponse replyStudentDiscussion(@Argument ReplyStudentDiscussionInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.discussion.write_self");
        String tenantId = accessSupport.verifiedTenantId(principal, input.tenantId());
        StudentDiscussionCommentResponse reply = service.reply(new ReplyCommand(
                tenantId, principal.userId(), input.idempotencyKey(),
                input.postId(), input.parentCommentId(), input.content(), safe(input.attachmentIds())
        ));
        service.notifyMentioned(tenantId, principal.userId(), input.postId(), reply.id(), input.mentionUserIds());
        return reply;
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionPostResponse createStudentDiscussionAsTeacher(@Argument CreateTeacherDiscussionInput input) {
        DiscussionModerator teacher = moderator(input.tenantId());
        StudentDiscussionPostResponse post = service.teacherCreateDiscussion(teacher, input.classId(), new CreateDiscussionCommand(teacher.tenantId(),
                teacher.userId(), input.idempotencyKey(), input.title(), input.content(), null, List.of(), input.subject()));
        service.notifyMentioned(teacher.tenantId(), teacher.userId(), post.id(), post.id(), input.mentionUserIds());
        return post;
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionCommentResponse replyStudentDiscussionAsTeacher(@Argument ReplyStudentDiscussionInput input) {
        DiscussionModerator teacher = moderator(input.tenantId());
        StudentDiscussionCommentResponse reply = service.teacherReply(teacher, new ReplyCommand(teacher.tenantId(), teacher.userId(), input.idempotencyKey(),
                input.postId(), input.parentCommentId(), input.content(), safe(input.attachmentIds())));
        service.notifyMentioned(teacher.tenantId(), teacher.userId(), input.postId(), reply.id(), input.mentionUserIds());
        return reply;
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionReactionResponse setStudentDiscussionReactionAsTeacher(@Argument SetStudentDiscussionReactionInput input) {
        DiscussionModerator teacher = moderator(input.tenantId());
        return service.teacherSetReaction(teacher, new SetReactionCommand(teacher.tenantId(), teacher.userId(),
                input.targetType(), input.targetId(), input.reaction()));
    }

    @MutationMapping
    @ElearningDiscussionWriteSelf
    public boolean followStudentDiscussion(@Argument FollowStudentDiscussionInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.discussion.write_self");
        return service.followDiscussion(accessSupport.verifiedTenantId(principal, input.tenantId()), principal.userId(),
                input.postId(), Boolean.TRUE.equals(input.follow()));
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionPostResponse setStudentDiscussionPinned(@Argument SetStudentDiscussionPinnedInput input) {
        return service.setDiscussionPinned(moderator(input.tenantId()), input.postId(), Boolean.TRUE.equals(input.pinned()));
    }

    /** A null commentId clears the chosen answer. */
    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionPostResponse acceptStudentDiscussionReply(@Argument AcceptStudentDiscussionReplyInput input) {
        return service.acceptDiscussionReply(moderator(input.tenantId()), input.postId(), input.commentId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myQuestionThreads")
    @ElearningDashboardRead
    public List<QuestionThreadResponse> myQuestionThreads(@Argument String status, @Argument String tenantId,
                                                        @Argument Boolean includeCorrectAnswer) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return questionThreads.list(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), false, false, status,
                !Boolean.FALSE.equals(includeCorrectAnswer));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "questionThread")
    @ElearningDashboardRead
    public QuestionThreadResponse questionThread(@Argument String id, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return questionThreads.detail(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), false, id);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "teacherQuestionThreads")
    @ElearningDiscussionModerate
    public List<QuestionThreadResponse> teacherQuestionThreads(@Argument String status, @Argument String tenantId,
                                                             @Argument Boolean includeCorrectAnswer) {
        DiscussionModerator teacher = moderator(tenantId);
        return questionThreads.list(teacher.tenantId(), teacher.userId(), admin(), true, status,
                !Boolean.FALSE.equals(includeCorrectAnswer));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "teacherQuestionThread")
    @ElearningDiscussionModerate
    public QuestionThreadResponse teacherQuestionThread(@Argument String id, @Argument String tenantId) {
        DiscussionModerator teacher = moderator(tenantId);
        return questionThreads.detail(teacher.tenantId(), teacher.userId(), admin(), id);
    }

    @MutationMapping
    @ElearningDiscussionWriteSelf
    public QuestionThreadResponse askTeacherAboutQuestion(@Argument AskTeacherAboutQuestionInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.discussion.write_self");
        return questionThreads.ask(accessSupport.verifiedTenantId(principal, input.tenantId()), principal.userId(),
                input.idempotencyKey(), input.assignmentId(), input.questionIndex() == null ? 0 : input.questionIndex(),
                input.questionPrompt(), input.studentAnswerText(), input.message(), safe(input.attachmentIds()));
    }

    @MutationMapping
    @ElearningDiscussionWriteSelf
    public QuestionThreadResponse sendQuestionThreadMessage(@Argument SendQuestionThreadMessageInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.discussion.write_self");
        return questionThreads.send(accessSupport.verifiedTenantId(principal, input.tenantId()), principal.userId(), false,
                input.threadId(), input.message(), safe(input.attachmentIds()));
    }

    @MutationMapping
    @ElearningDashboardRead
    public boolean markStudentQuestionThreadRead(@Argument String threadId, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return questionThreads.markRead(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), threadId);
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public QuestionThreadResponse answerQuestionThread(@Argument SendQuestionThreadMessageInput input) {
        DiscussionModerator teacher = moderator(input.tenantId());
        return questionThreads.send(teacher.tenantId(), teacher.userId(), admin(), input.threadId(), input.message(),
                safe(input.attachmentIds()));
    }

    @MutationMapping
    @ElearningDiscussionWriteSelf
    public StudentDiscussionReactionResponse setStudentDiscussionReaction(@Argument SetStudentDiscussionReactionInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.discussion.write_self");
        return service.setReaction(new SetReactionCommand(
                accessSupport.verifiedTenantId(principal, input.tenantId()), principal.userId(),
                input.targetType(), input.targetId(), input.reaction()
        ));
    }

    @MutationMapping
    @ElearningAnnouncementReadSelf
    public AnnouncementReadResponse markStudentAnnouncementRead(@Argument MarkStudentAnnouncementReadInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.announcement.read_self");
        return service.markAnnouncementRead(new MarkAnnouncementReadCommand(
                accessSupport.verifiedTenantId(principal, input.tenantId()), principal.userId(), input.announcementId()
        ));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "discussionModerationClasses")
    @ElearningDiscussionModerate
    public List<StudentDiscussionModerationClassResponse> discussionModerationClasses(@Argument String tenantId) {
        return service.discussionModerationClasses(moderator(tenantId));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "discussionModerationFeed")
    @ElearningDiscussionModerate
    public StudentDiscussionFeedResponse discussionModerationFeed(@Argument StudentDiscussionModerationFeedInput input) {
        return service.discussionModerationFeed(moderator(input.tenantId()), input.classId(),
                input.page() == null ? 0 : input.page(), input.size() == null ? 20 : input.size());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "discussionModerationComments")
    @ElearningDiscussionModerate
    public StudentDiscussionCommentPageResponse discussionModerationComments(
            @Argument String postId, @Argument String parentId, @Argument Integer page, @Argument Integer size,
            @Argument String tenantId) {
        return service.discussionModerationComments(moderator(tenantId), postId, parentId,
                page == null ? 0 : page, size == null ? 20 : size);
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionModerationResponse setStudentDiscussionHidden(@Argument SetStudentDiscussionHiddenInput input) {
        return service.setDiscussionHidden(moderator(input.tenantId()), input.targetType(), input.targetId(),
                Boolean.TRUE.equals(input.hidden()));
    }

    @MutationMapping
    @ElearningDiscussionModerate
    public StudentDiscussionModerationResponse deleteStudentDiscussionItem(@Argument DeleteStudentDiscussionItemInput input) {
        return service.deleteDiscussionItem(moderator(input.tenantId()), input.targetType(), input.targetId());
    }

    /** "Thi đua" board of the student's own class or grade, by XP; no entries once the teacher switched it off. */
    @SchemaMapping(typeName = "ElearningQuery", field = "studentClassLeaderboard")
    @ElearningDashboardRead
    public ClassLeaderboardResponse studentClassLeaderboard(@Argument StudentClassLeaderboardInput input,
                                                            @Argument Boolean viewerOnly) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        StudentClassLeaderboardInput safe = input == null ? new StudentClassLeaderboardInput(null, null, null, null) : input;
        return service.studentClassLeaderboard(
                accessSupport.verifiedTenantId(principal, safe.tenantId()), principal.userId(), safe.classId(),
                safe.period(), safe.scope(), Boolean.TRUE.equals(viewerOnly));
    }

    /** The student hides themselves from classmates on the board; they still see their own rank. */
    @MutationMapping
    @ElearningDashboardRead
    public boolean setMyLeaderboardHidden(@Argument SetMyLeaderboardHiddenInput input) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return service.setMyLeaderboardHidden(accessSupport.verifiedTenantId(principal, input.tenantId()),
                principal.userId(), Boolean.TRUE.equals(input.hidden()));
    }

    /** Tier of the authenticated student; the tenant comes from the principal. */
    @SchemaMapping(typeName = "ElearningQuery", field = "myTier")
    @ElearningDashboardRead
    public MyTierResponse myTier(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myTier(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myRank")
    @ElearningDashboardRead
    public StudentRankResponse myRank(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myRank(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myRankHistory")
    @ElearningDashboardRead
    public StudentRankHistoryResponse myRankHistory(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myRankHistory(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "gradeRankBoard")
    @ElearningDashboardRead
    public List<RankBoardEntryResponse> gradeRankBoard(@Argument Integer limit, @Argument String scope, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.gradeRankBoard(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), limit, scope);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "masterRankBoard")
    @ElearningDashboardRead
    public List<RankBoardEntryResponse> masterRankBoard(@Argument Integer limit, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.masterRankBoard(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), limit);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "assignmentXpPreview")
    @ElearningDashboardRead
    public AssignmentXpPreviewResponse assignmentXpPreview(@Argument String assignmentId, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.assignmentXpPreview(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), assignmentId);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "selfPracticeCatalog")
    @ElearningDashboardRead
    public SelfPracticeCatalogResponse selfPracticeCatalog(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.selfPracticeCatalog(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "selfPracticePartQuestionIds")
    @ElearningDashboardRead
    public List<String> selfPracticePartQuestionIds(@Argument String quizId, @Argument int part, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.selfPracticePartQuestionIds(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), quizId, part);
    }

    /** BUG-050: curriculum managers switch topics on or off in the students' Tự ôn for the whole tenant. */
    @SchemaMapping(typeName = "ElearningQuery", field = "selfPracticeTopics")
    @CurriculumManage
    public List<SelfPracticeTopicResponse> selfPracticeTopics(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("curriculum.manage");
        return tiers.selfPracticeTopics(accessSupport.verifiedTenantId(principal, tenantId));
    }

    @MutationMapping
    @CurriculumManage
    public int setSelfPracticeTopicsVisible(@Argument List<String> topicIds, @Argument boolean visible, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("curriculum.manage");
        if (topicIds.size() > MAX_TOPICS_PER_TOGGLE) throw new BadRequestException("At most " + MAX_TOPICS_PER_TOGGLE + " topics at once.");
        return tiers.setSelfPracticeTopicsVisible(accessSupport.verifiedTenantId(principal, tenantId), topicIds, visible);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "assignmentRankChanges")
    @ElearningDashboardRead
    public List<RankLpChangeResponse> assignmentRankChanges(@Argument String assignmentId, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.assignmentRankChanges(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), assignmentId);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "tierTable")
    @ElearningDashboardRead
    public List<TierTableRowResponse> tierTable(@Argument String weekStart, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.tierTable(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), weekStart);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myFrames")
    @ElearningDashboardRead
    public MyFramesResponse myFrames(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myFrames(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @MutationMapping
    @ElearningDashboardRead
    public MyFramesResponse selectFrame(@Argument String tierKey, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.selectFrame(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), tierKey);
    }

    @MutationMapping
    @ElearningDashboardRead
    public boolean acknowledgeTierPromotion(@Argument String weekStart, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.acknowledgeTierPromotion(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), weekStart);
    }

    @MutationMapping
    @ElearningDashboardRead
    public boolean acknowledgeRankMove(@Argument String id, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.acknowledgeRankMove(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), id);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myPet")
    @ElearningDashboardRead
    public StudentPetResponse myPet(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myPet(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse choosePet(@Argument String species, @Argument String name, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.choosePet(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), species, name);
    }

    @MutationMapping
    @ElearningDashboardRead
    public PetEggResponse buyPetEgg(@Argument String offer, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.buyPetEgg(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), offer);
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse incubatePetEgg(@Argument String eggId, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.incubatePetEgg(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), eggId);
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse openPetEgg(@Argument String eggId, @Argument String name, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.openPetEgg(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), eggId, name);
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse swapPets(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.swapPets(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse raisePet(@Argument String petId, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.raisePet(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), petId);
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse showPet(@Argument String petId, @Argument boolean shown, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.showPet(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), petId, shown);
    }

    /** Older clients only: a PET is never let go any more (owner 30/12/2026), so this answers with the PETs as they are. */
    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse releaseRestingPet(@Argument String tenantId) {
        return myPet(tenantId);
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myTheme")
    @ElearningDashboardRead
    public String myTheme(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myTheme(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @MutationMapping
    @ElearningDashboardRead
    public String setMyTheme(@Argument String theme, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.setMyTheme(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), theme);
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentPetResponse feedPet(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.feedPet(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    /** Same guard as the leaderboard admin screens, narrowed to tenant-wide admins; runs for the caller's tenant only. */
    @MutationMapping
    @ElearningLeaderboardManage
    public int runStudentTierUpdate(@Argument String tenantId) {
        LeaderboardManager admin = manager(tenantId);
        if (!admin()) throw new ForbiddenException("Running the tier update requires a tenant-wide admin.");
        return tiers.runTierUpdate(admin.tenantId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "leaderboardClasses")
    @ElearningLeaderboardManage
    public List<LeaderboardClassResponse> leaderboardClasses(@Argument String tenantId) {
        return service.leaderboardClasses(manager(tenantId));
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "classLeaderboard")
    @ElearningLeaderboardManage
    public ClassLeaderboardResponse classLeaderboard(@Argument ClassLeaderboardInput input) {
        return service.classLeaderboard(manager(input.tenantId()), input.classId(), input.period());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "classRanks")
    @ElearningLeaderboardManage
    public List<ClassRankStudentResponse> classRanks(@Argument ClassLeaderboardInput input) {
        return service.classRanks(manager(input.tenantId()), input.classId());
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public LeaderboardClassResponse setClassLeaderboardEnabled(@Argument SetClassLeaderboardEnabledInput input) {
        return service.setClassLeaderboardEnabled(manager(input.tenantId()), input.classId(),
                Boolean.TRUE.equals(input.enabled()));
    }

    private DiscussionModerator moderator(String requestedTenantId) {
        return scope(requestedTenantId, "elearning.discussion.moderate");
    }

    private LeaderboardManager manager(String requestedTenantId) {
        DiscussionModerator scope = scope(requestedTenantId, "elearning.leaderboard.manage");
        return new LeaderboardManager(scope.tenantId(), scope.userId(), scope.tenantWide());
    }

    /** Whoever runs e-learning for the tenant opens every class; the permission holders below only their taught classes. */
    private DiscussionModerator scope(String requestedTenantId, String permission) {
        ErgPrincipal principal = requirePrincipal(permission);
        boolean tenantWide = accessSupport.runsElearningForTenant(principal);
        return new DiscussionModerator(accessSupport.verifiedTenantId(principal, requestedTenantId), principal.userId(), tenantWide);
    }

    /** The platform-wide admin: private question threads and the tier update stay theirs. */
    private boolean admin() { return accessSupport.isWildcardPrincipal(accessSupport.currentPrincipal()); }

    private ErgPrincipal requirePrincipal(String permission) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, permission, "*");
        return principal;
    }

    private List<String> safe(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    public record StudentDiscussionFeedInput(String tenantId, Integer page, Integer size, String filter, String subject) { }

    public record CreateStudentDiscussionInput(String tenantId, String idempotencyKey, String title, String content,
                                                String assignmentId, List<String> attachmentIds, String subject,
                                                List<String> mentionUserIds) { }
    public record CreateTeacherDiscussionInput(String tenantId, String classId, String idempotencyKey, String title,
                                               String content, String subject, List<String> mentionUserIds) { }
    public record FollowStudentDiscussionInput(String tenantId, String postId, Boolean follow) { }
    public record SetStudentDiscussionPinnedInput(String tenantId, String postId, Boolean pinned) { }
    public record AcceptStudentDiscussionReplyInput(String tenantId, String postId, String commentId) { }
    public record AskTeacherAboutQuestionInput(String tenantId, String idempotencyKey, String assignmentId, Integer questionIndex,
                                               String questionPrompt, String studentAnswerText, String message,
                                               List<String> attachmentIds) { }
    public record SendQuestionThreadMessageInput(String tenantId, String threadId, String message, List<String> attachmentIds) { }
    public record ReplyStudentDiscussionInput(String tenantId, String idempotencyKey, String postId,
                                               String parentCommentId, String content, List<String> attachmentIds,
                                               List<String> mentionUserIds) { }
    public record SetStudentDiscussionReactionInput(String tenantId, String targetType, String targetId, String reaction) { }
    public record MarkStudentAnnouncementReadInput(String tenantId, String announcementId) { }
    public record StudentDiscussionModerationFeedInput(String tenantId, String classId, Integer page, Integer size) { }
    public record SetStudentDiscussionHiddenInput(String tenantId, String targetType, String targetId, Boolean hidden) { }
    public record DeleteStudentDiscussionItemInput(String tenantId, String targetType, String targetId) { }
    public record StudentClassLeaderboardInput(String tenantId, String classId, String period, String scope) { }
    public record ClassLeaderboardInput(String tenantId, String classId, String period) { }
    public record SetMyLeaderboardHiddenInput(String tenantId, Boolean hidden) { }
    public record SetClassLeaderboardEnabledInput(String tenantId, String classId, Boolean enabled) { }
}
