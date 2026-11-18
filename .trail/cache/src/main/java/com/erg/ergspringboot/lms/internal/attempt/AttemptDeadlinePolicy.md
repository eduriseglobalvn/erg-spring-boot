# src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptDeadlinePolicy.java

- AttemptDeadlinePolicy · class · L16-L90 — final class AttemptDeadlinePolicy
- AttemptDeadlinePolicy · method · L20-L22 — AttemptDeadlinePolicy(Duration submitGrace)
- submitGrace · method · L24-L26 — Duration submitGrace()
- deadline · method · L29-L37 — OffsetDateTime deadline(Assignment assignment, OffsetDateTime startedAt)
- effectiveDeadline · method · L40-L43 — OffsetDateTime effectiveDeadline(Attempt attempt, Assignment assignment)
- isExpired · method · L45-L48 — boolean isExpired(Attempt attempt, Assignment assignment, OffsetDateTime now)
- ensureOpen · method · L50-L50 — void ensureOpen(Assignment a, OffsetDateTime now)
- ensureSubmitAllowed · method · L53-L63 — boolean ensureSubmitAllowed(Attempt attempt, Assignment assignment, OffsetDateTime submitted)
- snapshotDeadline · method · L65-L75 — private OffsetDateTime snapshotDeadline(Attempt attempt)
- snapshotInteger · method · L77-L87 — private Integer snapshotInteger(Attempt attempt, String key)
- map · method · L89-L89 — private <K,V> Map<K,V> map(Map<K,V> value)
