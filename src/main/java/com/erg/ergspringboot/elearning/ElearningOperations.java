package com.erg.ergspringboot.elearning;

import java.util.List;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesBackfillResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesStateResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.AnnouncementReadResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassLeaderboardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassRankStudentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.LeaderboardClassResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetRosterStudentResponse;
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
import com.erg.ergspringboot.elearning.api.ElearningCommands.CreateDiscussionCommand;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DashboardReadQuery;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DiscussionCommentsQuery;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DiscussionFeedQuery;
import com.erg.ergspringboot.elearning.api.ElearningCommands.DiscussionModerator;
import com.erg.ergspringboot.elearning.api.ElearningCommands.LeaderboardManager;
import com.erg.ergspringboot.elearning.api.ElearningCommands.MarkAnnouncementReadCommand;
import com.erg.ergspringboot.elearning.api.ElearningCommands.ReplyCommand;
import com.erg.ergspringboot.elearning.api.ElearningCommands.SetReactionCommand;
import com.erg.ergspringboot.elearning.api.StudentDashboardReadScope;
import com.erg.ergspringboot.elearning.internal.engagement.ClassLeaderboardService;
import com.erg.ergspringboot.elearning.internal.engagement.PetRosterService;
import com.erg.ergspringboot.elearning.internal.engagement.RankSeriesService;
import com.erg.ergspringboot.elearning.internal.engagement.RankSettingsService;
import com.erg.ergspringboot.elearning.internal.engagement.StudentDiscussionModerationService;
import com.erg.ergspringboot.elearning.internal.engagement.DiscussionMentionService;
import com.erg.ergspringboot.elearning.internal.engagement.StudentEngagementService;
import com.erg.ergspringboot.elearning.internal.readmodel.StudentDashboardReadService;
import org.springframework.stereotype.Service;

/**
 * Public ELEARNING application boundary for persistent student flows; it
 * forwards to the module-internal dashboard and engagement services.
 */
@Service
public class ElearningOperations {

    private final StudentDashboardReadService dashboard;
    private final StudentEngagementService engagement;
    private final StudentDiscussionModerationService moderation;
    private final ClassLeaderboardService leaderboard;
    private final RankSettingsService rankSettings;
    private final RankSeriesService rankSeries;
    private final DiscussionMentionService mentions;
    private final PetRosterService petRoster;

    public ElearningOperations(
            StudentDashboardReadService dashboard,
            StudentEngagementService engagement,
            StudentDiscussionModerationService moderation,
            ClassLeaderboardService leaderboard,
            RankSettingsService rankSettings,
            RankSeriesService rankSeries,
            DiscussionMentionService mentions,
            PetRosterService petRoster
    ) {
        this.petRoster = petRoster;
        this.mentions = mentions;
        this.dashboard = dashboard;
        this.engagement = engagement;
        this.moderation = moderation;
        this.leaderboard = leaderboard;
        this.rankSettings = rankSettings;
        this.rankSeries = rankSeries;
    }

    public RankSeriesStateResponse controlRankSeries(LeaderboardManager manager, String classId, String studentId, String action, String reason,
                                                   int expectedWins, int expectedLosses) {
        return rankSeries.control(manager(manager), classId, studentId, action, reason, expectedWins, expectedLosses);
    }

    public RankSeriesBackfillResponse backfillRankSeries(String tenantId, String userId, boolean apply, String studentId) {
        return rankSeries.backfill(tenantId, userId, apply, studentId);
    }

    public StudentDashboardResponse studentDashboard(DashboardReadQuery query) {
        return dashboard.studentDashboard(new StudentDashboardReadScope(
                query.userId(), query.tenantId(), query.requestedTenantId(), query.requestedStudentUserId(),
                safe(query.roles()), safe(query.permissions()), safe(query.deniedPermissions()), safe(query.portals()),
                query.accountType(), query.accessLevel(), query.requestedClassId(), query.assignmentLimit()));
    }

    public StudentDiscussionFeedResponse discussionFeed(DiscussionFeedQuery query) {
        return engagement.feed(new StudentEngagementService.FeedScope(
                query.tenantId(), query.actorUserId(), query.page(), query.size(), query.filter(), query.subject()));
    }

    public StudentDiscussionCommentPageResponse discussionComments(DiscussionCommentsQuery query) {
        return engagement.comments(new StudentEngagementService.CommentsScope(
                query.tenantId(), query.actorUserId(), query.postId(), query.parentId(), query.page(), query.size()));
    }

    public StudentDiscussionPostResponse createDiscussion(CreateDiscussionCommand command) {
        return engagement.createDiscussion(new StudentEngagementService.CreateDiscussionCommand(
                command.tenantId(), command.actorUserId(), command.idempotencyKey(), command.title(), command.content(),
                command.assignmentId(), safe(command.attachmentIds()), command.subject()));
    }

    public StudentDiscussionCommentResponse reply(ReplyCommand command) {
        return engagement.reply(new StudentEngagementService.ReplyCommand(
                command.tenantId(), command.actorUserId(), command.idempotencyKey(), command.postId(),
                command.parentCommentId(), command.content(), safe(command.attachmentIds())));
    }

    /** Tells the people named with "@" in the post or reply ({@code itemId}) the caller has just written. */
    public void notifyMentioned(String tenantId, String actorUserId, String postId, String itemId, List<String> userIds) {
        mentions.notifyMentioned(tenantId, actorUserId, postId, itemId, userIds);
    }

    /** A teacher or admin opens a thread for the students of a class they moderate. */
    public StudentDiscussionPostResponse teacherCreateDiscussion(DiscussionModerator moderator, String classId,
                                                                 CreateDiscussionCommand command) {
        String classIdChecked = moderation.requireClass(moderator(moderator), classId);
        return engagement.createInClass(new StudentEngagementService.CreateDiscussionCommand(
                moderator.tenantId(), moderator.userId(), command.idempotencyKey(), command.title(), command.content(),
                command.assignmentId(), safe(command.attachmentIds()), command.subject()), classIdChecked);
    }

    /** A teacher or admin replies in a thread of a class they moderate. */
    public StudentDiscussionCommentResponse teacherReply(DiscussionModerator moderator, ReplyCommand command) {
        String classId = moderation.requirePostClass(moderator(moderator), command.postId());
        return engagement.replyInClass(new StudentEngagementService.ReplyCommand(
                moderator.tenantId(), moderator.userId(), command.idempotencyKey(), command.postId(),
                command.parentCommentId(), command.content(), safe(command.attachmentIds())), classId);
    }

    public boolean followDiscussion(String tenantId, String actorUserId, String postId, boolean follow) {
        return engagement.follow(tenantId, actorUserId, postId, follow);
    }

    public StudentDiscussionPostResponse setDiscussionPinned(DiscussionModerator moderator, String postId, boolean pinned) {
        return moderation.setPinned(moderator(moderator), postId, pinned);
    }

    public StudentDiscussionPostResponse acceptDiscussionReply(DiscussionModerator moderator, String postId, String commentId) {
        return moderation.acceptReply(moderator(moderator), postId, commentId);
    }

    public StudentDiscussionReactionResponse setReaction(SetReactionCommand command) {
        return engagement.setReaction(new StudentEngagementService.SetReactionCommand(
                command.tenantId(), command.actorUserId(), command.targetType(), command.targetId(), command.reaction()));
    }

    /** A teacher or admin hearts a post or comment in a class they moderate. */
    public StudentDiscussionReactionResponse teacherSetReaction(DiscussionModerator moderator, SetReactionCommand command) {
        String classId = moderation.requireTargetClass(moderator(moderator), command.targetType(), command.targetId());
        return engagement.reactInClass(new StudentEngagementService.SetReactionCommand(
                moderator.tenantId(), moderator.userId(), command.targetType(), command.targetId().trim(), command.reaction()), classId);
    }

    public java.util.List<StudentDiscussionModerationClassResponse> discussionModerationClasses(DiscussionModerator moderator) {
        return moderation.classes(moderator(moderator));
    }

    public StudentDiscussionFeedResponse discussionModerationFeed(DiscussionModerator moderator, String classId, int page, int size) {
        return moderation.feed(moderator(moderator), classId, page, size);
    }

    public StudentDiscussionCommentPageResponse discussionModerationComments(
            DiscussionModerator moderator, String postId, String parentId, int page, int size) {
        return moderation.comments(moderator(moderator), postId, parentId, page, size);
    }

    public StudentDiscussionModerationResponse setDiscussionHidden(
            DiscussionModerator moderator, String targetType, String targetId, boolean hidden) {
        return moderation.setHidden(moderator(moderator), targetType, targetId, hidden);
    }

    public StudentDiscussionModerationResponse deleteDiscussionItem(DiscussionModerator moderator, String targetType, String targetId) {
        return moderation.delete(moderator(moderator), targetType, targetId);
    }

    public AnnouncementReadResponse markAnnouncementRead(MarkAnnouncementReadCommand command) {
        return engagement.markAnnouncementRead(new StudentEngagementService.MarkAnnouncementReadCommand(
                command.tenantId(), command.actorUserId(), command.announcementId()));
    }

    public ClassLeaderboardResponse studentClassLeaderboard(String tenantId, String userId, String classId,
                                                            String period, String scope) {
        return leaderboard.forStudent(tenantId, userId, classId, period, scope);
    }

    /** {@code viewerOnly}: the sidebar only needs the viewer's own row and rank. */
    public ClassLeaderboardResponse studentClassLeaderboard(String tenantId, String userId, String classId,
                                                            String period, String scope, boolean viewerOnly) {
        return leaderboard.forStudent(tenantId, userId, classId, period, scope, viewerOnly);
    }

    public boolean setMyLeaderboardHidden(String tenantId, String userId, boolean hidden) {
        return leaderboard.setHidden(tenantId, userId, hidden);
    }

    public java.util.List<LeaderboardClassResponse> leaderboardClasses(LeaderboardManager manager) {
        return leaderboard.classes(manager(manager));
    }

    public ClassLeaderboardResponse classLeaderboard(LeaderboardManager manager, String classId, String period) {
        return leaderboard.forManager(manager(manager), classId, period);
    }

    public java.util.List<ClassRankStudentResponse> classRanks(LeaderboardManager manager, String classId) {
        return leaderboard.classRanks(manager(manager), classId);
    }

    public LeaderboardClassResponse setClassLeaderboardEnabled(LeaderboardManager manager, String classId, boolean enabled) {
        return leaderboard.setEnabled(manager(manager), classId, enabled);
    }

    public StudentRankHistoryResponse studentRankHistory(LeaderboardManager manager, String classId, String studentId) {
        return leaderboard.studentRankHistory(manager(manager), classId, studentId);
    }

    public java.util.List<PetRosterStudentResponse> petRoster(LeaderboardManager manager, String classId) {
        return petRoster.roster(manager(manager), classId);
    }

    public RankSettingsResponse rankSettings(String tenantId) {
        return rankSettings.settings(tenantId);
    }

    public RankResetResponse saveRankReset(String tenantId, String userId, String startsOn, String name, String announcement) {
        return rankSettings.saveReset(tenantId, userId, startsOn, name, announcement);
    }

    public boolean deleteRankReset(String tenantId, String startsOn) {
        return rankSettings.deleteReset(tenantId, startsOn);
    }

    public RankEventResponse saveRankEvent(String tenantId, String userId, String id, String title, String note, String startsAt,
                                           String endsAt, Double multiplier, String kind, String species) {
        return rankSettings.saveEvent(tenantId, userId, id, title, note, startsAt, endsAt, multiplier, kind, species);
    }

    public boolean deleteRankEvent(String tenantId, String id) {
        return rankSettings.deleteEvent(tenantId, id);
    }

    public RankSettingsResponse setRankPause(String tenantId, String userId, String scope, boolean paused) {
        return rankSettings.setPause(tenantId, userId, scope, paused);
    }

    private ClassLeaderboardService.Manager manager(LeaderboardManager manager) {
        return new ClassLeaderboardService.Manager(manager.tenantId(), manager.userId(), manager.tenantWide());
    }

    private StudentDiscussionModerationService.Moderator moderator(DiscussionModerator moderator) {
        return new StudentDiscussionModerationService.Moderator(moderator.tenantId(), moderator.userId(), moderator.tenantWide());
    }

    private <T> java.util.List<T> safe(java.util.List<T> values) {
        return values == null ? java.util.List.of() : java.util.List.copyOf(values);
    }
}
