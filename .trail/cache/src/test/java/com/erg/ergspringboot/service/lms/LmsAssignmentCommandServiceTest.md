# src/test/java/com/erg/ergspringboot/service/lms/LmsAssignmentCommandServiceTest.java

- LmsAssignmentCommandServiceTest · class · L47-L332 — @ExtendWith(MockitoExtension.class) @MockitoSettings(strictness = Strictness.LENIENT) class LmsAssignmentCommandServiceTest
- setUp · method · L72-L106 — @BeforeEach void setUp()
- tearDown · method · L108-L111 — @AfterEach void tearDown()
- student · method · L113-L120 — private Student student(String id, String classId)
- activeVersion · method · L122-L131 — private QuizVersion activeVersion(String quizId)
- createClassModePinsActiveVersionAndFlattensRecipients · method · L133-L171 — @Test void createClassModePinsActiveVersionAndFlattensRecipients()
- createPersistsExplicitOfflineOptIn · method · L173-L191 — @Test void createPersistsExplicitOfflineOptIn()
- createIsIdempotentOnKey · method · L193-L219 — @Test void createIsIdempotentOnKey()
- createRejectsQuizWithNoPublishedVersion · method · L221-L236 — @Test void createRejectsQuizWithNoPublishedVersion()
- createGroupModeResolvesMembership · method · L238-L259 — @Test void createGroupModeResolvesMembership()
- createRejectsZeroRecipients · method · L261-L272 — @Test void createRejectsZeroRecipients()
- createRejectsMissingQuizIds · method · L274-L283 — @Test void createRejectsMissingQuizIds()
- teacherOutsideTheAssignmentClassCannotUpdateOrDeleteIt · method · L285-L302 — @Test void teacherOutsideTheAssignmentClassCannotUpdateOrDeleteIt()
- createRejectsRecipientsOutsideTheCallerScope · method · L304-L316 — @Test void createRejectsRecipientsOutsideTheCallerScope()
- updateRejectsUnknownAssignmentStatus · method · L318-L331 — @Test void updateRejectsUnknownAssignmentStatus()
