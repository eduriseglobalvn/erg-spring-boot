# src/test/java/com/erg/ergspringboot/service/lms/readmodel/LmsReadModelServiceTest.java

- LmsReadModelServiceTest · class · L60-L823 — @ExtendWith(MockitoExtension.class) class LmsReadModelServiceTest
- setUp · method · L87-L99 — @BeforeEach void setUp()
- tearDown · method · L101-L104 — @AfterEach void tearDown()
- readModelDelegatesAggregateProgressQuery · method · L106-L114 — @Test void readModelDelegatesAggregateProgressQuery()
- studentGroupsReturnsScopedGroupsWithMemberIdsWithoutNestedLookups · method · L116-L162 — @Test void studentGroupsReturnsScopedGroupsWithMemberIdsWithoutNestedLookups()
- assignmentProgressWorkspaceUsesAssignmentDetailSummaryAndAttemptPageProjections · method · L164-L340 — @Test void assignmentProgressWorkspaceUsesAssignmentDetailSummaryAndAttemptPageProjections()
- classWorkspaceReadModelNormalizesStatusAndDelegatesProjectionQuery · method · L342-L352 — @Test void classWorkspaceReadModelNormalizesStatusAndDelegatesProjectionQuery()
- classWorkspaceReadModelTreatsBlankStatusAsUnfiltered · method · L354-L364 — @Test void classWorkspaceReadModelTreatsBlankStatusAsUnfiltered()
- classWorkspaceMapsProjectionToDtoAndClampsStudentPageSize · method · L366-L450 — @Test void classWorkspaceMapsProjectionToDtoAndClampsStudentPageSize()
- classWorkspaceUsesOneClassProjectionOneRosterPageAndOneAssignmentPageWithoutNestedLookups · method · L452-L575 — @Test void classWorkspaceUsesOneClassProjectionOneRosterPageAndOneAssignmentPageWithoutNestedLookups()
- classWorkspaceIncludesScoreSummaryOnlyWhenRequested · method · L577-L625 — @Test void classWorkspaceIncludesScoreSummaryOnlyWhenRequested()
- classWorkspaceIncludesRiskSummaryOnlyWhenRequested · method · L627-L677 — @Test void classWorkspaceIncludesRiskSummaryOnlyWhenRequested()
- teacherHomeworkWorkspaceUsesBoundedAssignmentProjectionPageOnly · method · L679-L780 — @Test void teacherHomeworkWorkspaceUsesBoundedAssignmentProjectionPageOnly()
- teacherHomeworkWorkspaceUsesOneAssignmentPageWithDefaultsForEmptyResults · method · L782-L822 — @Test void teacherHomeworkWorkspaceUsesOneAssignmentPageWithDefaultsForEmptyResults()
