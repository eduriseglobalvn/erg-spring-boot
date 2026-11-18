# src/main/java/com/erg/ergspringboot/controller/lcms/graphql/LcmsSchoolOperationsGraphQlController.java

- LcmsSchoolOperationsGraphQlController · class · L17-L68 — @Controller public class LcmsSchoolOperationsGraphQlController
- LcmsSchoolOperationsGraphQlController · method · L22-L25 — public LcmsSchoolOperationsGraphQlController(SchoolQueryOperations queries, GraphQlAccessSupport accessSupport)
- schoolDirectory · method · L27-L39 — @SchemaMapping(typeName = "LcmsQuery", field = "schoolDirectory") @LcmsSchoolRead public SchoolDirectoryWorkspace schoolDirectory(@Argument SchoolDirectoryInput input)
- schoolOperations · method · L41-L61 — @SchemaMapping(typeName = "LcmsQuery", field = "schoolOperations") @LcmsSchoolRead public SchoolOperationsWorkspace schoolOperations( @Argument SchoolOperationsInput input, DataFetchingFieldSelectionSet selectionSet)
- SchoolDirectoryInput · struct · L63-L65 — public record SchoolDirectoryInput(String tenantId, String search, String status, String schoolType, Integer page, Integer size)
- empty · method · L64-L64 — static SchoolDirectoryInput empty()
- SchoolOperationsInput · struct · L67-L67 — public record SchoolOperationsInput(String tenantId, String schoolId)
