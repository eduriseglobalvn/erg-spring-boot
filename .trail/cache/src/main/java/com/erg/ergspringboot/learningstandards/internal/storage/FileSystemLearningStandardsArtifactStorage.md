# src/main/java/com/erg/ergspringboot/learningstandards/internal/storage/FileSystemLearningStandardsArtifactStorage.java

- FileSystemLearningStandardsArtifactStorage · class · L15-L59 — @Component public final class FileSystemLearningStandardsArtifactStorage implements LearningStandardsArtifactStorage
- FileSystemLearningStandardsArtifactStorage · method · L20-L23 — public FileSystemLearningStandardsArtifactStorage( @Value("${erg.learning-standards.storage-root:.erg-learning-standards}") String root)
- head · method · L25-L42 — @Override public Optional<ArtifactMetadata> head(String tenantId, String artifactKey)
- sha256 · method · L44-L58 — private String sha256(Path object) throws IOException
