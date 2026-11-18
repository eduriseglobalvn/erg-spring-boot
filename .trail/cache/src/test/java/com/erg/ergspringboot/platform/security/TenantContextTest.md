# src/test/java/com/erg/ergspringboot/platform/security/TenantContextTest.java

- TenantContextTest · class · L9-L87 — class TenantContextTest
- clearContext · method · L11-L14 — @AfterEach void clearContext()
- rejectsBlankTenantInsteadOfCreatingADefaultRequestContext · method · L16-L20 — @Test void rejectsBlankTenantInsteadOfCreatingADefaultRequestContext()
- trimsAndKeepsProvidedValues · method · L22-L29 — @Test void trimsAndKeepsProvidedValues()
- holderReturnsNullWhenUnset · method · L31-L34 — @Test void holderReturnsNullWhenUnset()
- holderRoundTripsAndClears · method · L36-L48 — @Test void holderRoundTripsAndClears()
- maintenanceContextIsExplicitlyMarked · method · L50-L56 — @Test void maintenanceContextIsExplicitlyMarked()
- nestedScopeRestoresPreviousContextAndIsIdempotent · method · L58-L70 — @Test void nestedScopeRestoresPreviousContextAndIsIdempotent()
- carrierContainsTenantMetadataButNoSecurityObject · method · L72-L86 — @Test void carrierContainsTenantMetadataButNoSecurityObject()
