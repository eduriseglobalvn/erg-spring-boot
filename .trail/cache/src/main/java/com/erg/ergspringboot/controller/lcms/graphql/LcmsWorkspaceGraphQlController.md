# src/main/java/com/erg/ergspringboot/controller/lcms/graphql/LcmsWorkspaceGraphQlController.java

- LcmsWorkspaceGraphQlController · class · L15-L115 — @Controller public class LcmsWorkspaceGraphQlController
- LcmsWorkspaceGraphQlController · method · L21-L27 — public LcmsWorkspaceGraphQlController( LcmsQueryOperations queries, GraphQlAccessSupport accessSupport )
- questionBankWorkspace · method · L29-L48 — @SchemaMapping(typeName = "LcmsQuery", field = "questionBankWorkspace") @LcmsWorkspaceRead public QuestionBankWorkspaceResponse questionBankWorkspace(@Argument QuestionBankWorkspaceInput input)
- accessManagementWorkspace · method · L50-L66 — @SchemaMapping(typeName = "LcmsQuery", field = "accessManagementWorkspace") @LcmsScopeRead public AccessManagementWorkspaceResponse accessManagementWorkspace(@Argument AccessManagementWorkspaceInput input)
- canReadEffectivePermissions · method · L68-L82 — private boolean canReadEffectivePermissions(ErgPrincipal principal)
- QuestionBankWorkspaceInput · struct · L84-L100 — public record QuestionBankWorkspaceInput( String tenantId, String search, String subjectId, String levelId, String topicId, String status, String quizKind, Boolean includeQuestions, Integer page, Integer size )
- empty · method · L97-L99 — static QuestionBankWorkspaceInput empty()
- AccessManagementWorkspaceInput · struct · L102-L114 — public record AccessManagementWorkspaceInput( String tenantId, String search, String roleId, String status, Integer page, Integer size )
- empty · method · L111-L113 — static AccessManagementWorkspaceInput empty()
