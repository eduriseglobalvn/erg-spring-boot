# src/test/java/com/erg/ergspringboot/controller/elearning/graphql/StudentEngagementGraphQlControllerTest.java

- StudentEngagementGraphQlControllerTest · class · L36-L128 — @ExtendWith(MockitoExtension.class) class StudentEngagementGraphQlControllerTest
- clearSecurityContext · method · L42-L45 — @AfterEach void clearSecurityContext()
- discussionFeedDerivesTenantAndActorFromPrincipal · method · L47-L60 — @Test void discussionFeedDerivesTenantAndActorFromPrincipal()
- createDiscussionIgnoresClientActorAndUsesAuthenticatedPrincipal · method · L62-L78 — @Test void createDiscussionIgnoresClientActorAndUsesAuthenticatedPrincipal()
- announcementReadRejectsCrossTenantRequestBeforeServiceCall · method · L80-L89 — @Test void announcementReadRejectsCrossTenantRequestBeforeServiceCall()
- announcementReadReturnsServiceResult · method · L91-L102 — @Test void announcementReadReturnsServiceResult()
- controller · method · L104-L106 — private StudentEngagementGraphQlController controller()
- authenticate · method · L108-L112 — private void authenticate(ErgPrincipal principal)
- principal · method · L114-L127 — private ErgPrincipal principal(String userId, String tenantId)
