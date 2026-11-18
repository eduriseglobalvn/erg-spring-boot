# src/main/java/com/erg/ergspringboot/crm/CrmOperations.java

- CrmOperations · class · L28-L90 — @Service public class CrmOperations
- CrmOperations · method · L34-L37 — public CrmOperations(CrmWorkspaceService workspace, CrmSchoolService schoolReads)
- workspace · method · L39-L41 — public WorkspaceResponse workspace(UserAccessContext access)
- workspace · method · L43-L45 — public WorkspaceResponse workspace(UserAccessContext access, int page, int size)
- updateLeadStatus · method · L47-L50 — public LeadResponse updateLeadStatus( UserAccessContext access, String leadId, UpdateLeadStatusRequest request)
- createOpportunity · method · L52-L55 — public OpportunityResponse createOpportunity( UserAccessContext access, String idempotencyKey, CreateOpportunityRequest request)
- updateOpportunity · method · L57-L60 — public OpportunityResponse updateOpportunity( UserAccessContext access, String opportunityId, UpdateOpportunityRequest request)
- createFollowUp · method · L62-L65 — public FollowUpResponse createFollowUp( UserAccessContext access, String idempotencyKey, CreateFollowUpRequest request)
- updateFollowUpCompletion · method · L67-L70 — public FollowUpResponse updateFollowUpCompletion( UserAccessContext access, String followUpId, UpdateFollowUpCompletionRequest request)
- createHandover · method · L72-L75 — public HandoverResponse createHandover( UserAccessContext access, String idempotencyKey, CreateHandoverRequest request)
- approveHandover · method · L77-L80 — public HandoverResponse approveHandover( UserAccessContext access, String handoverId, ApproveHandoverRequest request)
- schoolsBySeo · method · L82-L84 — public List<CrmSchoolSummaryResponse> schoolsBySeo(UserAccessContext access, String seoUserId, boolean signedOnly)
- performance · method · L86-L89 — public CrmSchoolPerformanceResponse performance( UserAccessContext access, String seoUserId, OffsetDateTime from, OffsetDateTime to)
