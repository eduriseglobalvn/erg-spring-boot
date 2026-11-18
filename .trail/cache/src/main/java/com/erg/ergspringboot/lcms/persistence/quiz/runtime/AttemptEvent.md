# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/runtime/AttemptEvent.java

- AttemptEvent · class · L21-L72 — @Data @NoArgsConstructor @AllArgsConstructor @Entity @Table( name = "attempt_events", indexes = { @Index(name = "idx_attempt_events_attempt_created", columnList = "attempt_id, created_at") } ) public class AttemptEvent
