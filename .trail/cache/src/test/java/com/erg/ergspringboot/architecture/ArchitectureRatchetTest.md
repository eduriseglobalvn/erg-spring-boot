# src/test/java/com/erg/ergspringboot/architecture/ArchitectureRatchetTest.java

- ArchitectureRatchetTest · class · L30-L237 — class ArchitectureRatchetTest
- useExplicitModuleDetection · method · L42-L45 — @BeforeAll static void useExplicitModuleDetection()
- baseEntityStableCoreContainsOnlyIdentityAndLifecycleTimestamps · method · L47-L58 — @Test void baseEntityStableCoreContainsOnlyIdentityAndLifecycleTimestamps() throws Exception
- externalImportsOfModuleInternalsCannotGrowBeyondReviewedBaseline · method · L60-L71 — @Test void externalImportsOfModuleInternalsCannotGrowBeyondReviewedBaseline() throws IOException
- horizontalLegacyPackagesCannotGainProductionTypes · method · L73-L84 — @Test void horizontalLegacyPackagesCannotGainProductionTypes() throws IOException
- onlyJpaEntitiesMayInheritMappedBaseEntity · method · L86-L103 — @Test void onlyJpaEntitiesMayInheritMappedBaseEntity() throws IOException
- checkedInModuleCatalogMatchesDiscoveredApplicationModules · method · L105-L117 — @Test void checkedInModuleCatalogMatchesDiscoveredApplicationModules() throws IOException
- processLocalPrototypeServicesRemainUnavailableOutsidePrototypeProfile · method · L119-L137 — @Test void processLocalPrototypeServicesRemainUnavailableOutsidePrototypeProfile() throws IOException
- migratedLegacyPackagesStayRemoved · method · L139-L154 — @Test void migratedLegacyPackagesStayRemoved() throws IOException
- discoverExternalInternalImports · method · L156-L195 — private Set<String> discoverExternalInternalImports() throws IOException
- readInternalAccessBaseline · method · L197-L208 — private Map<String, BaselineEntry> readInternalAccessBaseline() throws IOException
- readHorizontalBaseline · method · L210-L219 — private Map<String, Integer> readHorizontalBaseline() throws IOException
- javaFiles · method · L221-L224 — private Stream<Path> javaFiles(Path root) throws IOException
- sourcePackage · method · L226-L230 — private String sourcePackage(String source)
- relative · method · L232-L234 — private String relative(Path path)
- BaselineEntry · struct · L236-L236 — private record BaselineEntry(String owner, LocalDate expiresOn)
