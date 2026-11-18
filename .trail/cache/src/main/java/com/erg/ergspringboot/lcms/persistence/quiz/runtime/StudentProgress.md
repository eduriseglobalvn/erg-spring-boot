# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/runtime/StudentProgress.java

- StudentProgress · class · L22-L88 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "student_progress", indexes = { @Index(name = "idx_student_progress_quiz_status", columnList = "quiz_id, status"), @Index(name = "idx_student_progress_class_quiz", columnList = "class_id, quiz_id") } ) public class StudentProgress extends BaseEntity
