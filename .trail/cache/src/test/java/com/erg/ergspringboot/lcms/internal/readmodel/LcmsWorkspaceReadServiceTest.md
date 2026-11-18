# src/test/java/com/erg/ergspringboot/lcms/internal/readmodel/LcmsWorkspaceReadServiceTest.java

- LcmsWorkspaceReadServiceTest · class · L39-L398 — @ExtendWith(MockitoExtension.class) class LcmsWorkspaceReadServiceTest
- setUp · method · L71-L84 — @BeforeEach void setUp()
- serviceIsReadOnly · method · L86-L92 — @Test void serviceIsReadOnly()
- questionBankWorkspaceMapsRepositoryProjectionsAndClampsPageSize · method · L94-L214 — @Test void questionBankWorkspaceMapsRepositoryProjectionsAndClampsPageSize()
- questionBankWorkspaceSkipsUsageCountBatchWhenQuestionPageIsEmpty · method · L216-L254 — @Test void questionBankWorkspaceSkipsUsageCountBatchWhenQuestionPageIsEmpty()
- questionBankWorkspaceCanSkipQuestionPageForQuizBankReads · method · L256-L297 — @Test void questionBankWorkspaceCanSkipQuestionPageForQuizBankReads()
- accessManagementWorkspaceMapsUsersOptionsAndEffectivePermissionsWhenEnabled · method · L299-L356 — @Test void accessManagementWorkspaceMapsUsersOptionsAndEffectivePermissionsWhenEnabled()
- accessManagementWorkspaceOmitsEffectivePermissionsWhenDisabled · method · L358-L383 — @Test void accessManagementWorkspaceOmitsEffectivePermissionsWhenDisabled()
- questionUsageCount · method · L385-L397 — private QuestionUsageCountProjection questionUsageCount(String questionId, Long usageCount)
- {anonymous} · class · L386-L396 — new QuestionUsageCountProjection()
- getQuestionId · method · L387-L390 — @Override public String getQuestionId()
- getUsageCount · method · L392-L395 — @Override public Long getUsageCount()
