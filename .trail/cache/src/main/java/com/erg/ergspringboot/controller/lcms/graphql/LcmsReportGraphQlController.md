# src/main/java/com/erg/ergspringboot/controller/lcms/graphql/LcmsReportGraphQlController.java

- LcmsReportGraphQlController · class · L18-L52 — @Controller public class LcmsReportGraphQlController
- LcmsReportGraphQlController · method · L24-L27 — public LcmsReportGraphQlController(QuizReportService queries, GraphQlAccessSupport accessSupport)
- quizQuestionAnalytics · method · L29-L38 — @SchemaMapping(typeName = "LcmsQuery", field = "quizQuestionAnalytics") @LcmsReportRead public QuestionAnalyticsResponse quizQuestionAnalytics(@Argument String quizVersionId)
- assignmentReport · method · L40-L51 — @SchemaMapping(typeName = "LcmsQuery", field = "assignmentReport") @LcmsReportRead public AssignmentReportResponse assignmentReport( @Argument String assignmentId, @Argument Integer page, @Argument Integer size )
