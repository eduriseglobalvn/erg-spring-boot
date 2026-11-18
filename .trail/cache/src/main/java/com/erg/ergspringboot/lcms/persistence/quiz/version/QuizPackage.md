# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/version/QuizPackage.java

- QuizPackage · class · L25-L135 — @Data @NoArgsConstructor @AllArgsConstructor @Entity @Table( name = "quiz_packages", indexes = { @Index(name = "idx_quiz_packages_quiz_version", columnList = "quiz_id, quiz_version"), @Index(name = "idx_quiz_packages_tenant_quiz", columnList = "tenant_id, quiz_id") } ) public class QuizPackage
- onCreate · method · L120-L129 — @PrePersist protected void onCreate()
- onUpdate · method · L131-L134 — @PreUpdate protected void onUpdate()
