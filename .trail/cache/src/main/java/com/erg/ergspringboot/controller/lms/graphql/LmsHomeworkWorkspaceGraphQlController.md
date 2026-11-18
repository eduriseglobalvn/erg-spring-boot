# src/main/java/com/erg/ergspringboot/controller/lms/graphql/LmsHomeworkWorkspaceGraphQlController.java

- LmsHomeworkWorkspaceGraphQlController · class · L21-L150 — @Controller public class LmsHomeworkWorkspaceGraphQlController
- LmsHomeworkWorkspaceGraphQlController · method · L28-L36 — public LmsHomeworkWorkspaceGraphQlController( LmsQueryOperations queries, GraphQlAccessSupport accessSupport, LmsAssignmentAccessPolicy assignmentAccess )
- teacherHomeworkWorkspace · method · L38-L54 — @SchemaMapping(typeName = "LmsQuery", field = "teacherHomeworkWorkspace") @LmsAssignmentRead public TeacherHomeworkWorkspaceResponse teacherHomeworkWorkspace(@Argument TeacherHomeworkWorkspaceInput input)
- assignmentProgressWorkspace · method · L56-L76 — @SchemaMapping(typeName = "LmsQuery", field = "assignmentProgressWorkspace") @LmsAssignmentProgressRead public AssignmentProgressWorkspaceResponse assignmentProgressWorkspace(@Argument AssignmentProgressWorkspaceInput input)
- studentGroups · method · L78-L95 — @SchemaMapping(typeName = "LmsQuery", field = "studentGroups") @LmsAssignmentRead public StudentGroupWorkspaceResponse studentGroups(@Argument StudentGroupsInput input)
- requirePrincipalUserId · method · L97-L103 — private String requirePrincipalUserId(ErgPrincipal principal)
- readableClassIds · method · L105-L114 — private List<String> readableClassIds(ErgPrincipal principal)
- TeacherHomeworkWorkspaceInput · struct · L116-L126 — public record TeacherHomeworkWorkspaceInput( String tenantId, String status, Integer page, Integer size )
- empty · method · L123-L125 — static TeacherHomeworkWorkspaceInput empty()
- AssignmentProgressWorkspaceInput · struct · L128-L139 — public record AssignmentProgressWorkspaceInput( String tenantId, @jakarta.validation.constraints.NotBlank(message = "assignmentId is required") String assignmentId, String attemptStatus, @jakarta.validation.constraints.Min(0) Integer page, @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) Integer size )
- empty · method · L136-L138 — static AssignmentProgressWorkspaceInput empty()
- StudentGroupsInput · struct · L141-L149 — public record StudentGroupsInput( String tenantId, String classId )
- empty · method · L146-L148 — static StudentGroupsInput empty()
