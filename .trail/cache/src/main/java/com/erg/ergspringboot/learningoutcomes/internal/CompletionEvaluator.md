# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/CompletionEvaluator.java

- CompletionEvaluator · class · L37-L160 — @Service public class CompletionEvaluator
- CompletionEvaluator · method · L49-L64 — public CompletionEvaluator( LearningPathNodeRepository nodes, LearningPathCompletionRepository completions, LearningPathLookup lookup, OutcomeVisibilityPolicy visibility, OutcomeReceiptStore receipts, OutcomeAuditTrail audit, ApplicationEventPublisher events)
- evaluateCompletion · method · L66-L132 — @Transactional("postgresTransactionManager") public CompletionResponse evaluateCompletion(UserAccessContext access, String learningPathId, EvaluateCompletionRequest request, String idempotencyKey, String correlationId)
- completions · method · L134-L146 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public List<CompletionResponse> completions(UserAccessContext access, String learnerId)
- findCompletion · method · L148-L152 — private LearningPathCompletion findCompletion(String tenant, String id)
- normalizeRefs · method · L154-L159 — private List<String> normalizeRefs(List<String> refs)
