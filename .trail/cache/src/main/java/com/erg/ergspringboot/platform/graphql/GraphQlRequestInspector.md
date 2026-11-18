# src/main/java/com/erg/ergspringboot/platform/graphql/GraphQlRequestInspector.java

- GraphQlRequestInspector · class · L11-L159 — final class GraphQlRequestInspector
- GraphQlRequestInspector · method · L18-L19 — private GraphQlRequestInspector()
- containsIntrospection · method · L21-L23 — static boolean containsIntrospection(String query)
- maxDepth · method · L25-L52 — static int maxDepth(String query)
- aliasCount · method · L54-L82 — static int aliasCount(String query)
- looksLikeAlias · method · L84-L100 — private static boolean looksLikeAlias(String query, int colonIndex)
- isGraphQlNameStart · method · L102-L104 — private static boolean isGraphQlNameStart(char c)
- isGraphQlNamePart · method · L106-L108 — private static boolean isGraphQlNamePart(char c)
- containsSensitiveVariable · method · L110-L128 — static boolean containsSensitiveVariable(JsonNode variables)
- containsOversizedVariableArray · method · L130-L144 — static boolean containsOversizedVariableArray(JsonNode node, int maxItems)
- isSensitiveName · method · L146-L158 — private static boolean isSensitiveName(String name)
