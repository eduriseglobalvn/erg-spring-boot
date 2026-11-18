# src/test/java/com/erg/ergspringboot/curriculum/CurriculumOperationsTest.java

- CurriculumOperationsTest · class · L39-L231 — @ExtendWith(MockitoExtension.class) class CurriculumOperationsTest
- setUp · method · L71-L84 — @BeforeEach void setUp()
- validateTopicChainRejectsTopicOutsideLevel · method · L86-L99 — @Test void validateTopicChainRejectsTopicOutsideLevel()
- archiveTopicMarksOnlyThatTopicArchived · method · L101-L115 — @Test void archiveTopicMarksOnlyThatTopicArchived()
- hardDeleteLevelRejectsDraftLevelWithChildTopics · method · L117-L128 — @Test void hardDeleteLevelRejectsDraftLevelWithChildTopics()
- hardDeleteTopicAllowsEmptyDraftTopic · method · L130-L141 — @Test void hardDeleteTopicAllowsEmptyDraftTopic()
- topicImpactUsesRealDependencyCounts · method · L143-L165 — @Test void topicImpactUsesRealDependencyCounts()
- subjectImpactAggregatesContentPlacementsFromChildTopics · method · L167-L191 — @Test void subjectImpactAggregatesContentPlacementsFromChildTopics()
- access · method · L193-L195 — private UserAccessContext access()
- subject · method · L197-L206 — private CurriculumSubject subject(String id, String status)
- level · method · L208-L218 — private CurriculumLevel level(String id, String subjectId, String status)
- topic · method · L220-L230 — private CurriculumTopic topic(String id, String levelId, String status)
