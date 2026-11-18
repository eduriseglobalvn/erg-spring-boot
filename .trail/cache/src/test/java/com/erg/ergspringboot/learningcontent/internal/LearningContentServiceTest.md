# src/test/java/com/erg/ergspringboot/learningcontent/internal/LearningContentServiceTest.java

- LearningContentServiceTest · class · L38-L367 — @ExtendWith(MockitoExtension.class) class LearningContentServiceTest
- setUp · method · L58-L68 — @BeforeEach void setUp()
- createsCanonicalContentItemWithDefaults · method · L70-L88 — @Test void createsCanonicalContentItemWithDefaults()
- createsGoogleSlidesLectureAsOneCanonicalAggregate · method · L90-L130 — @Test void createsGoogleSlidesLectureAsOneCanonicalAggregate()
- rejectsNonGoogleSlidesLectureUrlBeforeWriting · method · L132-L139 — @Test void rejectsNonGoogleSlidesLectureUrlBeforeWriting()
- listsCanonicalContentItemsByTopicWithAssets · method · L141-L195 — @Test void listsCanonicalContentItemsByTopicWithAssets()
- createsCanonicalContentAssetWithMetadata · method · L197-L225 — @Test void createsCanonicalContentAssetWithMetadata()
- attachesContentAssetOnlyWhenItemAndAssetShareTenant · method · L227-L253 — @Test void attachesContentAssetOnlyWhenItemAndAssetShareTenant()
- rejectsAttachmentWhenAssetIsMissingForTenant · method · L255-L267 — @Test void rejectsAttachmentWhenAssetIsMissingForTenant()
- placesContentItemOnlyWhenTopicAndContentShareTenant · method · L269-L293 — @Test void placesContentItemOnlyWhenTopicAndContentShareTenant()
- rejectsPlacementWhenTopicIsMissingForTenant · method · L295-L303 — @Test void rejectsPlacementWhenTopicIsMissingForTenant()
- removesPlacementWithoutDeletingCanonicalContent · method · L305-L318 — @Test void removesPlacementWithoutDeletingCanonicalContent()
- reordersPlacementsWithinTopic · method · L320-L341 — @Test void reordersPlacementsWithinTopic()
- rejectsReorderWhenAnyPlacementDoesNotBelongToTopic · method · L343-L355 — @Test void rejectsReorderWhenAnyPlacementDoesNotBelongToTopic()
- placement · method · L357-L366 — private TopicContentItem placement(String id, int sortOrder)
