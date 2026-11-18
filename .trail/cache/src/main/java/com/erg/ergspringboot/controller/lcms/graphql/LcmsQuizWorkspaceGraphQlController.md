# src/main/java/com/erg/ergspringboot/controller/lcms/graphql/LcmsQuizWorkspaceGraphQlController.java

- LcmsQuizWorkspaceGraphQlController · class · L19-L87 — @Controller public class LcmsQuizWorkspaceGraphQlController
- LcmsQuizWorkspaceGraphQlController · method · L25-L31 — public LcmsQuizWorkspaceGraphQlController( LcmsQueryOperations queries, GraphQlAccessSupport accessSupport )
- quizWorkspace · method · L33-L51 — @SchemaMapping(typeName = "LcmsQuery", field = "quizWorkspace") @LcmsQuizWorkspaceRead public QuizWorkspaceResponse quizWorkspace(@Argument QuizWorkspaceInput input)
- quizDraft · method · L53-L60 — @SchemaMapping(typeName = "LcmsQuery", field = "quizDraft") @LcmsQuizWorkspaceRead public QuizDraftDocumentResponse quizDraft(@Argument String quizId)
- quizVersions · method · L62-L69 — @SchemaMapping(typeName = "LcmsQuery", field = "quizVersions") @LcmsQuizWorkspaceRead public QuizVersionHistoryResponse quizVersions(@Argument String quizId)
- QuizWorkspaceInput · struct · L71-L86 — public record QuizWorkspaceInput( String tenantId, String search, String subjectId, String levelId, String categoryId, String status, String kind, Integer page, Integer size )
- empty · method · L83-L85 — static QuizWorkspaceInput empty()
