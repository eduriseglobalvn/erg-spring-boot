# src/main/java/com/erg/ergspringboot/elearning/ElearningOperations.java

- ElearningOperations · class · L24-L75 — @Service public class ElearningOperations
- ElearningOperations · method · L30-L36 — public ElearningOperations( StudentDashboardReadService dashboard, StudentEngagementService engagement )
- studentDashboard · method · L38-L43 — public StudentDashboardResponse studentDashboard(DashboardReadQuery query)
- discussionFeed · method · L45-L48 — public StudentDiscussionFeedResponse discussionFeed(DiscussionFeedQuery query)
- createDiscussion · method · L50-L54 — public StudentDiscussionPostResponse createDiscussion(CreateDiscussionCommand command)
- reply · method · L56-L60 — public StudentDiscussionCommentResponse reply(ReplyCommand command)
- setReaction · method · L62-L65 — public StudentDiscussionReactionResponse setReaction(SetReactionCommand command)
- markAnnouncementRead · method · L67-L70 — public AnnouncementReadResponse markAnnouncementRead(MarkAnnouncementReadCommand command)
- safe · method · L72-L74 — private <T> java.util.List<T> safe(java.util.List<T> values)
