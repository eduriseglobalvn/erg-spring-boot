# src/main/java/com/erg/ergspringboot/learningstandards/LearningStandardsPort.java

- LearningStandardsPort · interface · L16-L40 — public interface LearningStandardsPort
- createPackage · method · L17-L18 — PackageResponse createPackage(UserAccessContext access, CreatePackageRequest request, String idempotencyKey, String correlationId);
- packages · method · L20-L20 — List<PackageResponse> packages(UserAccessContext access, String status);
- validatePackage · method · L22-L24 — PackageResponse validatePackage(UserAccessContext access, String packageId, ValidatePackageRequest request, String idempotencyKey, String correlationId);
- packageById · method · L26-L26 — PackageResponse packageById(UserAccessContext access, String packageId);
- launchPackage · method · L28-L28 — PackageResponse launchPackage(UserAccessContext access, String packageId);
- createLtiRegistration · method · L30-L32 — LtiRegistrationResponse createLtiRegistration(UserAccessContext access, CreateLtiRegistrationRequest request, String idempotencyKey, String correlationId);
- launchLti · method · L34-L36 — LtiLaunchResponse launchLti(UserAccessContext access, String registrationId, LtiLaunchRequest request, String idempotencyKey, String correlationId);
- ingestXapi · method · L38-L39 — XapiStatementResponse ingestXapi(UserAccessContext access, XapiStatementRequest request, String idempotencyKey, String correlationId);
