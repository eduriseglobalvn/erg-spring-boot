# src/test/java/com/erg/ergspringboot/platform/security/EffectivePermissionResolverTest.java

- EffectivePermissionResolverTest · class · L21-L97 — class EffectivePermissionResolverTest
- overrideTable · method · L25-L39 — static Stream<Arguments> overrideTable()
- overrideSemantics · method · L41-L57 — @ParameterizedTest(name = "{0} expires={1} roleGrant={2}") @MethodSource("overrideTable") void overrideSemantics(String grantType, OffsetDateTime expiresAt, boolean roleGrant, boolean expectGranted, boolean expectDenied)
- scopedAssignmentRolesGrantButExplicitDenyStillWins · method · L59-L74 — @Test void scopedAssignmentRolesGrantButExplicitDenyStillWins()
- educationUnitScopeTypesAreSharedAndCaseInsensitive · method · L76-L83 — @Test void educationUnitScopeTypesAreSharedAndCaseInsensitive()
- role · method · L85-L96 — private Role role(String name, String... permissions)
