# src/test/java/com/erg/ergspringboot/config/ErgPropertyKeysAreBoundTest.java

- ErgPropertyKeysAreBoundTest · class · L36-L173 — class ErgPropertyKeysAreBoundTest
- everyErgKeyInApplicationYmlIsConsumedByMainCode · method · L46-L58 — @Test void everyErgKeyInApplicationYmlIsConsumedByMainCode() throws IOException
- ergLeafKeys · method · L60-L69 — @SuppressWarnings("unchecked") private static Set<String> ergLeafKeys() throws IOException
- collectLeaves · method · L71-L81 — @SuppressWarnings("unchecked") private static void collectLeaves(String path, Map<String, Object> node, Set<String> keys)
- referencedKeys · method · L84-L102 — private static Set<String> referencedKeys() throws IOException
- conditionKeys · method · L104-L113 — private static Set<String> conditionKeys(String attributes)
- configurationPropertiesClasses · method · L115-L126 — private static Map<String, Class<?>> configurationPropertiesClasses()
- boundToField · method · L129-L133 — private static boolean boundToField(String key, Map<String, Class<?>> propertyClasses)
- bindsTo · method · L135-L147 — private static boolean bindsTo(Class<?> type, String[] segments)
- findField · method · L149-L158 — private static Field findField(Class<?> type, String name)
- camelCase · method · L160-L172 — private static String camelCase(String kebab)
