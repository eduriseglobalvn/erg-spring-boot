# src/main/java/com/erg/ergspringboot/learningstandards/LearningStandardsResponses.java

- LearningStandardsResponses · class · L6-L63 — public final class LearningStandardsResponses
- LearningStandardsResponses · method · L7-L8 — private LearningStandardsResponses()
- PackageResponse · struct · L10-L27 — public record PackageResponse( String id, String tenantId, String title, String standard, String packageVersion, String artifactKey, String artifactSha256, long byteSize, String manifestSha256, String manifestIdentifier, String launchPath, String status, String quarantineReason, long recordVersion, OffsetDateTime createdAt, OffsetDateTime updatedAt)
- LtiRegistrationResponse · struct · L29-L40 — public record LtiRegistrationResponse( String id, String tenantId, String issuer, String clientId, String deploymentId, String allowedTargetHost, String status, long recordVersion, OffsetDateTime createdAt, OffsetDateTime updatedAt)
- LtiLaunchResponse · struct · L42-L48 — public record LtiLaunchResponse( String registrationId, String subject, String targetLinkUri, String status, OffsetDateTime acceptedAt)
- XapiStatementResponse · struct · L50-L62 — public record XapiStatementResponse( String id, String tenantId, String statementId, String actorHash, String verb, String objectId, String payloadSha256, String status, OffsetDateTime occurredAt, OffsetDateTime receivedAt, long recordVersion)
