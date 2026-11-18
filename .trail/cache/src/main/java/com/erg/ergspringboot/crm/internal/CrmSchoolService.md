# src/main/java/com/erg/ergspringboot/crm/internal/CrmSchoolService.java

- CrmSchoolService · class · L37-L219 — @Service public class CrmSchoolService
- CrmSchoolService · method · L50-L62 — public CrmSchoolService( EducationUnitRepository educationUnitRepository, CrmSchoolProfileRepository profileRepository, CrmSchoolDealRepository dealRepository, CrmSchoolContactRepository contactRepository, AuthorizationOperations authorization )
- schoolsBySeo · method · L69-L94 — @Transactional(readOnly = true) public List<CrmSchoolSummaryResponse> schoolsBySeo(UserAccessContext access, String seoUserId, boolean signedOnly)
- performance · method · L96-L141 — @Transactional(readOnly = true) public CrmSchoolPerformanceResponse performance( UserAccessContext access, String seoUserId, OffsetDateTime from, OffsetDateTime to )
- requireSeoAccess · method · L143-L155 — private void requireSeoAccess(UserAccessContext access, String seoUserId)
- value · method · L157-L159 — private long value(Long value)
- summary · method · L161-L171 — private CrmSchoolSummaryResponse summary(CrmSchoolDeal deal, EducationUnit school, CrmSchoolProfile profile, CrmSchoolContact contact)
- contactResponse · method · L173-L185 — private SchoolContactResponse contactResponse(CrmSchoolContact contact)
- referrerResponse · method · L187-L197 — private SchoolReferrerResponse referrerResponse(CrmSchoolProfile profile)
- primaryContacts · method · L199-L206 — private Map<String, CrmSchoolContact> primaryContacts(String tenantId, Collection<String> schoolIds)
- byId · method · L208-L210 — private <T> Map<String, T> byId(Collection<T> items, Function<T, String> id)
- stageIs · method · L212-L214 — private boolean stageIs(CrmSchoolDeal deal, String stage)
- firstNonBlank · method · L216-L218 — private String firstNonBlank(String first, String second)
