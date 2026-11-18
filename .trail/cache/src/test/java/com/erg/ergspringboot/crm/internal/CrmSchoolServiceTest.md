# src/test/java/com/erg/ergspringboot/crm/internal/CrmSchoolServiceTest.java

- CrmSchoolServiceTest · class · L39-L195 — @ExtendWith(MockitoExtension.class) class CrmSchoolServiceTest
- clearSecurityContext · method · L53-L56 — @AfterEach void clearSecurityContext()
- listsSignedSchoolsForSeoWithPrimaryContactAndReferrer · method · L58-L81 — @Test void listsSignedSchoolsForSeoWithPrimaryContactAndReferrer()
- seoStaffCannotReadAnotherSeoPipelineWithoutAnalyticsPermission · method · L83-L92 — @Test void seoStaffCannotReadAnotherSeoPipelineWithoutAnalyticsPermission()
- analyticsReaderSeesOnlySchoolsInsideTenantAndManagedScope · method · L94-L113 — @Test void analyticsReaderSeesOnlySchoolsInsideTenantAndManagedScope()
- calculatesSeoConversionAndRevenueFromDealsInScope · method · L115-L138 — @Test void calculatesSeoConversionAndRevenueFromDealsInScope()
- service · method · L140-L142 — private CrmSchoolService service()
- access · method · L144-L146 — private UserAccessContext access(String userId, List<String> units)
- authenticate · method · L148-L153 — private void authenticate(String userId)
- school · method · L155-L162 — private EducationUnit school(String id, String name, String status)
- deal · method · L164-L175 — private CrmSchoolDeal deal(String id, String schoolId, String ownerUserId, String stage, BigDecimal revenue)
- profile · method · L177-L184 — private CrmSchoolProfile profile(String schoolId, String referrerUserId, String referrerName, String referrerPhone)
- contact · method · L186-L194 — private CrmSchoolContact contact(String schoolId, String position, String name, String phone, boolean primary)
