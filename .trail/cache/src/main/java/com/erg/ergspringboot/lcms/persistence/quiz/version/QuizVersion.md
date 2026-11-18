# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/version/QuizVersion.java

- QuizVersion · class · L22-L79 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "quiz_versions", indexes = { @Index(name = "idx_quiz_versions_tenant_quiz", columnList = "tenant_id, quiz_id, version_number") } ) public class QuizVersion extends BaseEntity
