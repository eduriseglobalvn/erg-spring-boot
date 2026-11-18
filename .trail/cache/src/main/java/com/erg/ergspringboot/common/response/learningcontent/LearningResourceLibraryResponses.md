# src/main/java/com/erg/ergspringboot/common/response/learningcontent/LearningResourceLibraryResponses.java

- LearningResourceLibraryResponses · class · L7-L69 — public final class LearningResourceLibraryResponses
- LearningResourceLibraryResponses · method · L9-L10 — private LearningResourceLibraryResponses()
- LearningResourceLibraryResponse · struct · L12-L20 — public record LearningResourceLibraryResponse( String tenantId, String educationUnitId, List<LearningResourceTaxonomyNodeResponse> taxonomyTree, PageResponse<LearningResourceCardResponse> resources, List<LearningResourceProgressResponse> progress, List<LearningRecentResourceResponse> recentOpened )
- LearningResourceTaxonomyNodeResponse · struct · L22-L36 — public record LearningResourceTaxonomyNodeResponse( String id, String kind, String label, String slug, String parentId, String subjectId, String categoryId, int sortOrder, String status, String description, long childCount, long resourceCount )
- LearningResourceCardResponse · struct · L38-L54 — public record LearningResourceCardResponse( String id, String subjectId, String gradeId, String categoryId, String sectionId, String topicId, String title, String slug, String subtitle, String thumbnailUrl, String visibility, String status, OffsetDateTime publishedAt, OffsetDateTime updatedAt )
- LearningResourceProgressResponse · struct · L56-L61 — public record LearningResourceProgressResponse( String resourceId, int progressRate, OffsetDateTime updatedAt )
- LearningRecentResourceResponse · struct · L63-L68 — public record LearningRecentResourceResponse( String resourceId, String title, OffsetDateTime openedAt )
