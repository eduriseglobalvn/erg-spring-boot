# src/main/java/com/erg/ergspringboot/controller/lms/graphql/LmsLearningResourceGraphQlController.java

- LmsLearningResourceGraphQlController · class · L12-L72 — @Controller public class LmsLearningResourceGraphQlController
- LmsLearningResourceGraphQlController · method · L18-L24 — public LmsLearningResourceGraphQlController( LearningResourceLibraryReadService learningResourceLibraryReadService, GraphQlAccessSupport accessSupport )
- learningResourceLibrary · method · L26-L51 — @SchemaMapping(typeName = "LmsQuery", field = "learningResourceLibrary") @LmsResourceRead public LearningResourceLibraryResponse learningResourceLibrary(@Argument LearningResourceLibraryInput input)
- LearningResourceLibraryInput · struct · L53-L71 — public record LearningResourceLibraryInput( String tenantId, String educationUnitId, String academicYear, String subjectId, String gradeId, String categoryId, String sectionId, String topicId, String status, String visibility, Integer page, Integer size )
- empty · method · L68-L70 — static LearningResourceLibraryInput empty()
