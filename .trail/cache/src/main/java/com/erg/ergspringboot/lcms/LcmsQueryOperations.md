# src/main/java/com/erg/ergspringboot/lcms/LcmsQueryOperations.java

- LcmsQueryOperations · class · L12-L26 — @Service public class LcmsQueryOperations
- LcmsQueryOperations · method · L16-L19 — @Autowired public LcmsQueryOperations(LcmsReadPort reads)
- quizWorkspace · method · L21-L21 — public QuizWorkspaceResponse quizWorkspace(String tenantId, String search, String subjectId, String levelId, String categoryId, String status, String kind, Integer page, Integer size)
- quizDraft · method · L22-L22 — public QuizDraftDocumentResponse quizDraft(String tenantId, String quizId)
- quizVersions · method · L23-L23 — public QuizVersionHistoryResponse quizVersions(String tenantId, String quizId)
- questionBankWorkspace · method · L24-L24 — public QuestionBankWorkspaceResponse questionBankWorkspace(String tenantId, String search, String subjectId, String levelId, String topicId, String status, String quizKind, Boolean includeQuestions, Integer page, Integer size)
- accessManagementWorkspace · method · L25-L25 — public AccessManagementWorkspaceResponse accessManagementWorkspace(String tenantId, String search, String roleId, String status, Integer page, Integer size, boolean includeEffectivePermissions)
