# src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java

- StudentEngagementResponses · class · L6-L71 — public final class StudentEngagementResponses
- StudentEngagementResponses · method · L8-L9 — private StudentEngagementResponses()
- StudentDiscussionFeedResponse · struct · L11-L18 — public record StudentDiscussionFeedResponse( List<StudentDiscussionPostResponse> items, int page, int size, long totalItems, boolean hasNext )
- StudentDiscussionPostResponse · struct · L20-L41 — public record StudentDiscussionPostResponse( String id, String authorId, String authorName, String authorInitials, String academicClassId, String className, String title, String content, OffsetDateTime createdAt, List<String> attachmentIds, String assignmentId, List<StudentDiscussionReactionCountResponse> reactions, String viewerReaction, List<StudentDiscussionCommentResponse> comments )
- empty · method · L36-L40 — public static StudentDiscussionPostResponse empty(String id)
- StudentDiscussionCommentResponse · struct · L43-L56 — public record StudentDiscussionCommentResponse( String id, String parentId, String authorId, String authorName, String authorInitials, String content, OffsetDateTime createdAt, List<String> attachmentIds, List<StudentDiscussionReactionCountResponse> reactions, String viewerReaction, List<StudentDiscussionCommentResponse> replies )
- StudentDiscussionReactionCountResponse · struct · L58-L59 — public record StudentDiscussionReactionCountResponse(String reaction, int count)
- StudentDiscussionReactionResponse · struct · L61-L67 — public record StudentDiscussionReactionResponse( String targetType, String targetId, String viewerReaction, List<StudentDiscussionReactionCountResponse> reactions )
- AnnouncementReadResponse · struct · L69-L70 — public record AnnouncementReadResponse(String announcementId, boolean read, OffsetDateTime readAt)
