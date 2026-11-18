# src/main/java/com/erg/ergspringboot/learningstandards/LearningStandardsOperations.java

- LearningStandardsOperations · class · L17-L64 — @Service public class LearningStandardsOperations
- LearningStandardsOperations · method · L21-L23 — public LearningStandardsOperations(LearningStandardsPort port)
- createPackage · method · L25-L28 — public PackageResponse createPackage(UserAccessContext access, CreatePackageRequest request, String idempotencyKey, String correlationId)
- packages · method · L30-L32 — public List<PackageResponse> packages(UserAccessContext access, String status)
- validatePackage · method · L34-L38 — public PackageResponse validatePackage(UserAccessContext access, String packageId, ValidatePackageRequest request, String idempotencyKey, String correlationId)
- packageById · method · L40-L42 — public PackageResponse packageById(UserAccessContext access, String packageId)
- launchPackage · method · L44-L46 — public PackageResponse launchPackage(UserAccessContext access, String packageId)
- createLtiRegistration · method · L48-L52 — public LtiRegistrationResponse createLtiRegistration(UserAccessContext access, CreateLtiRegistrationRequest request, String idempotencyKey, String correlationId)
- launchLti · method · L54-L58 — public LtiLaunchResponse launchLti(UserAccessContext access, String registrationId, LtiLaunchRequest request, String idempotencyKey, String correlationId)
- ingestXapi · method · L60-L63 — public XapiStatementResponse ingestXapi(UserAccessContext access, XapiStatementRequest request, String idempotencyKey, String correlationId)
