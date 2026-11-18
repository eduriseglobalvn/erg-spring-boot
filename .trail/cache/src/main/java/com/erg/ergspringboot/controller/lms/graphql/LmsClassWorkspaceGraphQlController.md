# src/main/java/com/erg/ergspringboot/controller/lms/graphql/LmsClassWorkspaceGraphQlController.java

- LmsClassWorkspaceGraphQlController · class · L12-L77 — @Controller public class LmsClassWorkspaceGraphQlController
- LmsClassWorkspaceGraphQlController · method · L18-L24 — public LmsClassWorkspaceGraphQlController( LmsQueryOperations queries, GraphQlAccessSupport accessSupport )
- classWorkspace · method · L26-L59 — @SchemaMapping(typeName = "LmsQuery", field = "classWorkspace") @LmsClassRead public ClassWorkspaceResponse classWorkspace(@Argument ClassWorkspaceInput input)
- ClassWorkspaceInput · struct · L61-L76 — public record ClassWorkspaceInput( String tenantId, @jakarta.validation.constraints.NotBlank(message = "classId is required") String classId, String schoolId, String studentStatus, @jakarta.validation.constraints.Min(0) Integer page, @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) Integer size, String assignmentStatus, @jakarta.validation.constraints.Min(0) Integer assignmentPage, @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) Integer assignmentSize )
- empty · method · L73-L75 — static ClassWorkspaceInput empty()
