# src/test/java/com/erg/ergspringboot/model/RelationalModelMappingTest.java

- RelationalModelMappingTest · class · L36-L207 — class RelationalModelMappingTest
- baseEntityIsAJpaMappedSuperclass · method · L38-L52 — @Test void baseEntityIsAJpaMappedSuperclass() throws NoSuchFieldException
- baseEntityAssignsUuidV7BeforePersistWhenIdIsMissing · method · L54-L63 — @Test void baseEntityAssignsUuidV7BeforePersistWhenIdIsMissing()
- postgresCoreModelsUseTheirGoTableNames · method · L65-L76 — @Test void postgresCoreModelsUseTheirGoTableNames()
- postgresCoreRelationshipsMirrorGormForeignKeys · method · L78-L96 — @Test void postgresCoreRelationshipsMirrorGormForeignKeys() throws NoSuchFieldException
- usersRolesAndPermissionsUseDirectJpaRelationships · method · L98-L114 — @Test void usersRolesAndPermissionsUseDirectJpaRelationships() throws NoSuchFieldException
- assertTable · method · L116-L119 — private static void assertTable(Class<?> modelClass, String tableName)
- assertManyToOne · method · L121-L136 — private static void assertManyToOne( Class<?> modelClass, String foreignKeyField, String fieldName, String joinColumn, boolean nullable ) throws NoSuchFieldException
- assertOneToOne · method · L138-L153 — private static void assertOneToOne( Class<?> modelClass, String foreignKeyField, String fieldName, String joinColumn, boolean nullable ) throws NoSuchFieldException
- assertOneToOneInverse · method · L155-L164 — private static void assertOneToOneInverse( Class<?> modelClass, String fieldName, String mappedBy ) throws NoSuchFieldException
- assertOneToManyInverse · method · L166-L175 — private static void assertOneToManyInverse( Class<?> modelClass, String fieldName, String mappedBy ) throws NoSuchFieldException
- assertManyToManyJoinTable · method · L177-L194 — private static void assertManyToManyJoinTable( Class<?> modelClass, String fieldName, String tableName, String joinColumn, String inverseJoinColumn ) throws NoSuchFieldException
- classExists · method · L196-L203 — private static boolean classExists(String className)
- TestEntity · class · L205-L206 — private static class TestEntity extends BaseEntity
