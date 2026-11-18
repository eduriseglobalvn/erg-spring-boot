# src/main/java/com/erg/ergspringboot/controller/elearning/graphql/StudentEngagementGraphQlController.java

- StudentEngagementGraphQlController · class · L25-L104 — @Controller public class StudentEngagementGraphQlController
- StudentEngagementGraphQlController · method · L31-L34 — public StudentEngagementGraphQlController(ElearningOperations service, GraphQlAccessSupport accessSupport)
- discussionFeed · method · L36-L45 — @SchemaMapping(typeName = "ElearningQuery", field = "discussionFeed") @ElearningDashboardRead public StudentDiscussionFeedResponse discussionFeed(@Argument StudentDiscussionFeedInput input)
- createStudentDiscussion · method · L47-L55 — @MutationMapping @ElearningDiscussionWriteSelf public StudentDiscussionPostResponse createStudentDiscussion(@Argument CreateStudentDiscussionInput input)
- replyStudentDiscussion · method · L57-L65 — @MutationMapping @ElearningDiscussionWriteSelf public StudentDiscussionCommentResponse replyStudentDiscussion(@Argument ReplyStudentDiscussionInput input)
- setStudentDiscussionReaction · method · L67-L75 — @MutationMapping @ElearningDiscussionWriteSelf public StudentDiscussionReactionResponse setStudentDiscussionReaction(@Argument SetStudentDiscussionReactionInput input)
- markStudentAnnouncementRead · method · L77-L84 — @MutationMapping @ElearningAnnouncementReadSelf public AnnouncementReadResponse markStudentAnnouncementRead(@Argument MarkStudentAnnouncementReadInput input)
- requirePrincipal · method · L86-L90 — private ErgPrincipal requirePrincipal(String permission)
- safe · method · L92-L94 — private List<String> safe(List<String> values)
- StudentDiscussionFeedInput · struct · L96-L96 — public record StudentDiscussionFeedInput(String tenantId, Integer page, Integer size)
- CreateStudentDiscussionInput · struct · L98-L99 — public record CreateStudentDiscussionInput(String tenantId, String idempotencyKey, String title, String content, String assignmentId, List<String> attachmentIds)
- ReplyStudentDiscussionInput · struct · L100-L101 — public record ReplyStudentDiscussionInput(String tenantId, String idempotencyKey, String postId, String parentCommentId, String content, List<String> attachmentIds)
- SetStudentDiscussionReactionInput · struct · L102-L102 — public record SetStudentDiscussionReactionInput(String tenantId, String targetType, String targetId, String reaction)
- MarkStudentAnnouncementReadInput · struct · L103-L103 — public record MarkStudentAnnouncementReadInput(String tenantId, String announcementId)
