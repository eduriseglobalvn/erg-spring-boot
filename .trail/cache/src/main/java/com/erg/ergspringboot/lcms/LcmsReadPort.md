# src/main/java/com/erg/ergspringboot/lcms/LcmsReadPort.java

- LcmsReadPort · interface · L10-L22 — public interface LcmsReadPort
- quizWorkspace · method · L11-L13 — QuizWorkspaceResponse quizWorkspace( String tenantId, String search, String subjectId, String levelId, String categoryId, String status, String kind, Integer page, Integer size);
- quizDraft · method · L14-L14 — QuizDraftDocumentResponse quizDraft(String tenantId, String quizId);
- quizVersions · method · L15-L15 — QuizVersionHistoryResponse quizVersions(String tenantId, String quizId);
- questionBankWorkspace · method · L16-L18 — QuestionBankWorkspaceResponse questionBankWorkspace( String tenantId, String search, String subjectId, String levelId, String topicId, String status, String quizKind, Boolean includeQuestions, Integer page, Integer size);
- accessManagementWorkspace · method · L19-L21 — AccessManagementWorkspaceResponse accessManagementWorkspace( String tenantId, String search, String roleId, String status, Integer page, Integer size, boolean includeEffectivePermissions);
