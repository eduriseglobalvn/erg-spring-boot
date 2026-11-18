# src/main/java/com/erg/ergspringboot/elearning/api/ElearningCommands.java

- ElearningCommands · class · L6-L66 — public final class ElearningCommands
- ElearningCommands · method · L8-L9 — private ElearningCommands()
- DashboardReadQuery · struct · L11-L24 — public record DashboardReadQuery( String userId, String tenantId, String requestedTenantId, String requestedStudentUserId, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals, String accountType, String accessLevel, String requestedClassId )
- DiscussionFeedQuery · struct · L26-L27 — public record DiscussionFeedQuery(String tenantId, String actorUserId, int page, int size)
- CreateDiscussionCommand · struct · L29-L38 — public record CreateDiscussionCommand( String tenantId, String actorUserId, String idempotencyKey, String title, String content, String assignmentId, List<String> attachmentIds )
- ReplyCommand · struct · L40-L49 — public record ReplyCommand( String tenantId, String actorUserId, String idempotencyKey, String postId, String parentCommentId, String content, List<String> attachmentIds )
- SetReactionCommand · struct · L51-L58 — public record SetReactionCommand( String tenantId, String actorUserId, String targetType, String targetId, String reaction )
- MarkAnnouncementReadCommand · struct · L60-L65 — public record MarkAnnouncementReadCommand( String tenantId, String actorUserId, String announcementId )
