# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/runtime/AttemptEventRepository.java

- AttemptEventRepository · interface · L7-L12 — public interface AttemptEventRepository extends JpaRepository<AttemptEvent, String>
- findByAttemptIdOrderByCreatedAtAsc · method · L9-L9 — List<AttemptEvent> findByAttemptIdOrderByCreatedAtAsc(String attemptId);
- existsById · method · L11-L11 — boolean existsById(String id);
