# src/test/java/com/erg/ergspringboot/model/BaseEntityIdentityContractTest.java

- BaseEntityIdentityContractTest · class · L11-L59 — class BaseEntityIdentityContractTest
- twoTransientEntitiesAreNeverEqualUnlessTheyAreSameReference · method · L13-L19 — @Test void twoTransientEntitiesAreNeverEqualUnlessTheyAreSameReference()
- persistedIdentityIgnoresMutableFieldsAndLifecycleTimestamps · method · L21-L28 — @Test void persistedIdentityIgnoresMutableFieldsAndLifecycleTimestamps()
- equalIdentifiersFromDifferentEntityTypesAreNotEqual · method · L30-L37 — @Test void equalIdentifiersFromDifferentEntityTypesAreNotEqual()
- hashCodeRemainsStableWhenPrePersistAssignsIdentifier · method · L39-L50 — @Test void hashCodeRemainsStableWhenPrePersistAssignsIdentifier() throws Exception
- role · method · L52-L58 — private Role role(String id, String name, OffsetDateTime updatedAt)
