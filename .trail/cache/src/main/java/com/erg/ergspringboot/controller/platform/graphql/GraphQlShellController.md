# src/main/java/com/erg/ergspringboot/controller/platform/graphql/GraphQlShellController.java

- GraphQlShellController · class · L6-L37 — @Controller public class GraphQlShellController
- lms · method · L9-L12 — @QueryMapping public LmsQuery lms()
- lcms · method · L14-L17 — @QueryMapping public LcmsQuery lcms()
- crm · method · L19-L22 — @QueryMapping public PlatformNamespace crm()
- elearning · method · L24-L27 — @QueryMapping public PlatformNamespace elearning()
- LmsQuery · struct · L29-L30 — public record LmsQuery(String namespace, String status)
- LcmsQuery · struct · L32-L33 — public record LcmsQuery(String namespace, String status)
- PlatformNamespace · struct · L35-L36 — public record PlatformNamespace(String namespace, String status)
