# src/main/java/com/erg/ergspringboot/controller/elearning/graphql/StudentDashboardGraphQlController.java

- StudentDashboardGraphQlController · class · L15-L70 — @Controller public class StudentDashboardGraphQlController
- StudentDashboardGraphQlController · method · L21-L27 — public StudentDashboardGraphQlController( ElearningOperations elearning, GraphQlAccessSupport accessSupport )
- studentDashboard · method · L29-L50 — @SchemaMapping(typeName = "ElearningQuery", field = "studentDashboard") @ElearningDashboardRead public StudentDashboardResponse studentDashboard(@Argument StudentDashboardInput input)
- safeList · method · L52-L54 — private List<String> safeList(List<String> values)
- StudentDashboardInput · struct · L56-L69 — public record StudentDashboardInput( String tenantId, String studentUserId, String classId )
- StudentDashboardInput · method · L62-L64 — public StudentDashboardInput(String tenantId, String studentUserId)
- empty · method · L66-L68 — static StudentDashboardInput empty()
