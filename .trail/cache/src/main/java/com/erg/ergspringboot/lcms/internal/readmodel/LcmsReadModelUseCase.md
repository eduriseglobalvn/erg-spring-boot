# src/main/java/com/erg/ergspringboot/lcms/internal/readmodel/LcmsReadModelUseCase.java

- LcmsReadModelUseCase · class · L14-L33 — @Primary @Service public class LcmsReadModelUseCase implements LcmsReadPort
- LcmsReadModelUseCase · method · L20-L26 — @Autowired public LcmsReadModelUseCase( LcmsQuizWorkspaceReadService quizWorkspaces, LcmsWorkspaceReadService workspaces)
- quizWorkspace · method · L28-L28 — @Override public QuizWorkspaceResponse quizWorkspace(String tenantId, String search, String subjectId, String levelId, String categoryId, String status, String kind, Integer page, Integer size)
- quizDraft · method · L29-L29 — @Override public QuizDraftDocumentResponse quizDraft(String tenantId, String quizId)
- quizVersions · method · L30-L30 — @Override public QuizVersionHistoryResponse quizVersions(String tenantId, String quizId)
- questionBankWorkspace · method · L31-L31 — @Override public QuestionBankWorkspaceResponse questionBankWorkspace(String tenantId, String search, String subjectId, String levelId, String topicId, String status, String quizKind, Boolean includeQuestions, Integer page, Integer size)
- accessManagementWorkspace · method · L32-L32 — @Override public AccessManagementWorkspaceResponse accessManagementWorkspace(String tenantId, String search, String roleId, String status, Integer page, Integer size, boolean includeEffectivePermissions)
