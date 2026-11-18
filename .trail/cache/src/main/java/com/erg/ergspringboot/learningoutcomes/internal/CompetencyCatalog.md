# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/CompetencyCatalog.java

- CompetencyCatalog · class · L25-L101 — @Service public class CompetencyCatalog
- CompetencyCatalog · method · L34-L43 — public CompetencyCatalog( CompetencyRepository competencies, OutcomeVisibilityPolicy visibility, OutcomeReceiptStore receipts, OutcomeAuditTrail audit)
- createCompetency · method · L45-L73 — @Transactional("postgresTransactionManager") public CompetencyResponse createCompetency(UserAccessContext access, CreateCompetencyRequest request, String idempotencyKey, String correlationId)
- competency · method · L75-L80 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public CompetencyResponse competency(UserAccessContext access, String competencyId)
- competencies · method · L82-L95 — @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public List<CompetencyResponse> competencies(UserAccessContext access, String educationUnitId)
- require · method · L97-L100 — private Competency require(String tenant, String id)
