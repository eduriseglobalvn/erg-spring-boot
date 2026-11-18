# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/LearningPathCommands.java

- LearningPathCommands · class · L43-L212 — @Service public class LearningPathCommands
- LearningPathCommands · method · L55-L70 — public LearningPathCommands( LearningPathRepository paths, LearningPathNodeRepository nodes, LearningPathLookup lookup, OutcomeVisibilityPolicy visibility, OutcomeReceiptStore receipts, OutcomeAuditTrail audit, ApplicationEventPublisher events)
- paths · method · L72-L92 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public List<LearningPathResponse> paths(UserAccessContext access, String status, String educationUnitId, String classId)
- createPath · method · L94-L124 — @Transactional("postgresTransactionManager") public LearningPathResponse createPath(UserAccessContext access, CreateLearningPathRequest request, String idempotencyKey, String correlationId)
- publishPath · method · L126-L155 — @Transactional("postgresTransactionManager") public LearningPathResponse publishPath(UserAccessContext access, String pathId, long expectedVersion, String idempotencyKey, String correlationId)
- addNode · method · L157-L197 — @Transactional("postgresTransactionManager") public PathNodeResponse addNode(UserAccessContext access, String pathId, AddPathNodeRequest request, String idempotencyKey, String correlationId)
- path · method · L199-L207 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public PathDetailResponse path(UserAccessContext access, String pathId)
- pathResponseWithNodeCount · method · L209-L211 — private LearningPathResponse pathResponseWithNodeCount(LearningPath path)
