# src/main/java/com/erg/ergspringboot/crm/internal/CrmWorkspaceMapper.java

- CrmWorkspaceMapper · class · L20-L113 — final class CrmWorkspaceMapper
- CrmWorkspaceMapper · method · L22-L23 — private CrmWorkspaceMapper()
- leadResponse · method · L25-L35 — static LeadResponse leadResponse(CrmSchoolProfile profile, EducationUnit unit, CrmSchoolContact contact)
- opportunityResponse · method · L37-L43 — static OpportunityResponse opportunityResponse(CrmSchoolDeal deal, CrmSchoolProfile profile)
- followUpResponse · method · L45-L51 — static FollowUpResponse followUpResponse(CrmSchoolActivity activity, CrmSchoolProfile profile)
- handoverResponse · method · L53-L58 — static HandoverResponse handoverResponse(CrmHandover handover)
- revenueRow · method · L60-L63 — static CrmSchoolDeal.RevenueLine revenueRow(RevenueLine line)
- costRow · method · L65-L68 — static CrmSchoolDeal.CostLine costRow(CostLine line)
- checklistRow · method · L70-L72 — static CrmSchoolDeal.ChecklistItem checklistRow(HandoverChecklistItem item)
- revenueLines · method · L74-L79 — static List<RevenueLine> revenueLines(List<CrmSchoolDeal.RevenueLine> rows)
- costLines · method · L81-L86 — static List<CostLine> costLines(List<CrmSchoolDeal.CostLine> rows)
- checklistItems · method · L88-L92 — static List<HandoverChecklistItem> checklistItems(List<CrmSchoolDeal.ChecklistItem> rows)
- safe · method · L94-L96 — static <T> List<T> safe(List<T> values)
- value · method · L98-L100 — static int value(Integer value)
- firstNonBlank · method · L102-L104 — static String firstNonBlank(String first, String second)
- text · method · L106-L108 — static String text(String value)
- amount · method · L110-L112 — static BigDecimal amount(BigDecimal value)
