# src/main/java/com/erg/ergspringboot/learningstandards/internal/LearningStandardsService.java

- LearningStandardsService · class · L68-L383 — @Service public class LearningStandardsService implements LearningStandardsPort
- LearningStandardsService · method · L87-L104 — @Autowired public LearningStandardsService( LearningPackageRepository packages, LtiRegistrationRepository registrations, XapiStatementRepository statements, LearningStandardsCommandReceiptRepository receipts, LearningStandardsArtifactStorage storage, LtiLaunchTokenVerifier ltiVerifier, ApplicationEventPublisher events, AuditOperations audit)
- createPackage · method · L106-L153 — @Override @Transactional("postgresTransactionManager") public PackageResponse createPackage(UserAccessContext access, CreatePackageRequest request, String idempotencyKey, String correlationId)
- packages · method · L155-L165 — @Override @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public List<PackageResponse> packages(UserAccessContext access, String status)
- validatePackage · method · L167-L219 — @Override @Transactional("postgresTransactionManager") public PackageResponse validatePackage(UserAccessContext access, String packageId, ValidatePackageRequest request, String idempotencyKey, String correlationId)
- packageById · method · L221-L227 — @Override @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public PackageResponse packageById(UserAccessContext access, String packageId)
- launchPackage · method · L229-L237 — @Override @Transactional(readOnly = true, transactionManager = "postgresTransactionManager") public PackageResponse launchPackage(UserAccessContext access, String packageId)
- createLtiRegistration · method · L239-L281 — @Override @Transactional("postgresTransactionManager") public LtiRegistrationResponse createLtiRegistration(UserAccessContext access, CreateLtiRegistrationRequest request, String idempotencyKey, String correlationId)
- launchLti · method · L283-L316 — @Override @Transactional("postgresTransactionManager") public LtiLaunchResponse launchLti(UserAccessContext access, String registrationId, LtiLaunchRequest request, String idempotencyKey, String correlationId)
- ingestXapi · method · L318-L363 — @Override @Transactional("postgresTransactionManager") public XapiStatementResponse ingestXapi(UserAccessContext access, XapiStatementRequest request, String idempotencyKey, String correlationId)
- findPackage · method · L365-L368 — private LearningPackage findPackage(String tenant, String id)
- findRegistration · method · L370-L373 — private LtiRegistration findRegistration(String tenant, String id)
- findStatement · method · L375-L378 — private XapiStatement findStatement(String tenant, String id)
- correlation · method · L380-L382 — private String correlation(String value, String fallback)
