# src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptCompletionEffects.java

- AttemptCompletionEffects · class · L15-L48 — final class AttemptCompletionEffects
- AttemptCompletionEffects · method · L23-L30 — AttemptCompletionEffects(AttemptEventRecorder events, AttemptProgressProjector progress, LmsReadCacheInvalidator caches, LmsAssignmentAccessPolicy policy, ApplicationEventPublisher publisher)
- submitted · method · L32-L42 — void submitted(Attempt saved, Assignment assignment, String tenant, LmsAttemptUseCase.Score score, OffsetDateTime submitted, boolean late)
- evictReads · method · L44-L47 — void evictReads(String tenant, Attempt attempt, Assignment assignment)
