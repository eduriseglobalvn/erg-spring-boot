# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/AttainmentRecorder.java

- AttainmentRecorder · class · L36-L152 — @Service public class AttainmentRecorder
- AttainmentRecorder · method · L49-L64 — public AttainmentRecorder( CompetencyRepository competencies, CompetencyAttainmentRepository attainments, LearningPathLookup lookup, OutcomeVisibilityPolicy visibility, OutcomeReceiptStore receipts, OutcomeAuditTrail audit, ApplicationEventPublisher events)
- recordAttainment · method · L66-L128 — @Transactional("postgresTransactionManager") public AttainmentResponse recordAttainment(UserAccessContext access, RecordAttainmentRequest request, String idempotencyKey, String correlationId)
- attainments · method · L130-L141 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public List<AttainmentResponse> attainments(UserAccessContext access, String learnerId)
- findCompetency · method · L143-L146 — private Competency findCompetency(String tenant, String id)
- findAttainment · method · L148-L151 — private CompetencyAttainment findAttainment(String tenant, String id)
