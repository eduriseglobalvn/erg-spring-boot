# src/test/java/com/erg/ergspringboot/platform/performance/GraphQlSchemaCompatibility.java

- GraphQlSchemaCompatibility · class · L18-L127 — final class GraphQlSchemaCompatibility
- GraphQlSchemaCompatibility · method · L20-L20 — private GraphQlSchemaCompatibility()
- breakingChanges · method · L22-L49 — static List<String> breakingChanges(String baseSdl, String revisionSdl)
- compareEnum · method · L51-L60 — private static void compareEnum( EnumTypeDefinition base, EnumTypeDefinition revision, List<String> changes)
- compareObject · method · L62-L78 — private static void compareObject( ObjectTypeDefinition base, ObjectTypeDefinition revision, List<String> changes)
- compareInput · method · L80-L94 — private static void compareInput( InputObjectTypeDefinition base, InputObjectTypeDefinition revision, List<String> changes)
- compareArguments · method · L96-L116 — private static void compareArguments( String coordinate, List<InputValueDefinition> base, List<InputValueDefinition> revision, List<String> changes)
- isNonNull · method · L118-L120 — private static boolean isNonNull(InputValueDefinition value)
- byName · method · L122-L126 — private static <T extends graphql.language.NamedNode<T>> Map<String, T> byName(List<T> values)
