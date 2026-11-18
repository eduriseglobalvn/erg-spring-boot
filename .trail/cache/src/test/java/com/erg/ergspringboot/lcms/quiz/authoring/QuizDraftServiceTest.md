# src/test/java/com/erg/ergspringboot/lcms/quiz/authoring/QuizDraftServiceTest.java

- QuizDraftServiceTest · class · L26-L100 — @ExtendWith(MockitoExtension.class) class QuizDraftServiceTest
- setUp · method · L40-L43 — @BeforeEach void setUp()
- draftAtVersion · method · L45-L52 — private QuizDraft draftAtVersion(long docVersion)
- stubLatestDraft · method · L54-L58 — private void stubLatestDraft(QuizDraft draft)
- saveDraftWithoutDocVersionIsLastWriteWins · method · L60-L78 — @Test void saveDraftWithoutDocVersionIsLastWriteWins()
- saveDraftWithMatchingDocVersionSucceeds · method · L80-L88 — @Test void saveDraftWithMatchingDocVersionSucceeds()
- saveDraftWithStaleDocVersionIsRejectedWhenClientOptsIn · method · L90-L99 — @Test void saveDraftWithStaleDocVersionIsRejectedWhenClientOptsIn()
