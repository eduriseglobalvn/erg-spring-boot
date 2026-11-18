# src/test/java/com/erg/ergspringboot/content/lifecycle/ContentLifecycleOperationsTest.java

- ContentLifecycleOperationsTest · class · L37-L204 — class ContentLifecycleOperationsTest
- clearSecurityContext · method · L52-L55 — @AfterEach void clearSecurityContext()
- rejectsMissingAuthenticatedPrincipalBeforeReadingTenantData · method · L57-L66 — @Test void rejectsMissingAuthenticatedPrincipalBeforeReadingTenantData()
- rejectsCallerSuppliedTenantOrActorMismatch · method · L68-L78 — @Test void rejectsCallerSuppliedTenantOrActorMismatch()
- tenantIsTakenFromVerifiedAccessContextAndForeignResourceIsNotLoaded · method · L80-L91 — @Test void tenantIsTakenFromVerifiedAccessContextAndForeignResourceIsNotLoaded()
- staleOptimisticVersionIsRejectedBeforeMutation · method · L93-L107 — @Test void staleOptimisticVersionIsRejectedBeforeMutation()
- duplicateIdempotencyReplaysOnlyWithinTheSameResourceKind · method · L109-L123 — @Test void duplicateIdempotencyReplaysOnlyWithinTheSameResourceKind()
- reviewSubmitterCannotApproveWithoutElevatedPermission · method · L125-L142 — @Test void reviewSubmitterCannotApproveWithoutElevatedPermission()
- validTransitionUpdatesCanonicalStateAndWritesTrail · method · L144-L161 — @Test void validTransitionUpdatesCanonicalStateAndWritesTrail()
- authenticate · method · L163-L169 — private void authenticate(String... permissions)
- access · method · L171-L173 — private static UserAccessContext access(String tenant, String user)
- request · method · L175-L178 — private static ContentLifecycleRequests.TransitionRequest request( String target, String key, String reason)
- item · method · L180-L188 — private static ContentItem item(String id, String tenant, long version)
- transition · method · L190-L203 — private static ContentLifecycleTransition transition( String kind, String id, String from, String to, String actor)
