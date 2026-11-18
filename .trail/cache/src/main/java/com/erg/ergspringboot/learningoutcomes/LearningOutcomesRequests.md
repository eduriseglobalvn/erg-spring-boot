# src/main/java/com/erg/ergspringboot/learningoutcomes/LearningOutcomesRequests.java

- LearningOutcomesRequests · class · L9-L73 — public final class LearningOutcomesRequests
- LearningOutcomesRequests · method · L10-L11 — private LearningOutcomesRequests()
- CreateLearningPathRequest · struct · L13-L18 — public record CreateLearningPathRequest( @NotBlank String title, String description, String educationUnitId, String classId)
- PublishLearningPathRequest · struct · L20-L21 — public record PublishLearningPathRequest(@NotNull Long expectedVersion)
- AddPathNodeRequest · struct · L23-L29 — public record AddPathNodeRequest( @NotBlank String contentRefId, @NotBlank String contentKind, @NotNull Integer sortOrder, boolean required, @NotNull Long expectedPathVersion)
- CreateCompetencyRequest · struct · L31-L36 — public record CreateCompetencyRequest( @NotBlank String code, @NotBlank String name, String description, String educationUnitId)
- RecordAttainmentRequest · struct · L38-L49 — public record RecordAttainmentRequest( @NotBlank String learnerId, @NotBlank String competencyId, String learningPathId, String classId, @NotBlank String evidenceRef, Integer progressPercent)
- RecordAttainmentRequest · method · L45-L48 — public RecordAttainmentRequest(String learnerId, String competencyId, String learningPathId, String classId, String evidenceRef)
- IssueCertificateRequest · struct · L51-L57 — public record IssueCertificateRequest( @NotBlank String learnerId, @NotBlank String learningPathId, @NotBlank String certificateNumber, @NotBlank String evidenceRef, OffsetDateTime expiresAt)
- EvaluateCompletionRequest · struct · L59-L67 — public record EvaluateCompletionRequest( @NotBlank String learnerId, @NotNull Long expectedVersion, @NotNull List<String> completedContentRefIds, @NotBlank String evidenceRef)
- RevokeCertificateRequest · struct · L69-L72 — public record RevokeCertificateRequest( @NotNull Long expectedVersion, @NotBlank String reason)
