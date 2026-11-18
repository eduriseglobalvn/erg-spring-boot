# src/test/java/com/erg/ergspringboot/config/persistence/JpaRegistrationCatalogTest.java

- JpaRegistrationCatalogTest · class · L14-L126 — class JpaRegistrationCatalogTest
- everyEntityPackageIsExplicitlyEnabledOrExplicitlyDormant · method · L18-L42 — @Test void everyEntityPackageIsExplicitlyEnabledOrExplicitlyDormant() throws IOException
- managedTypesUseOnlyEnabledPackagesAndKeepDormantEntitiesOut · method · L44-L61 — @Test void managedTypesUseOnlyEnabledPackagesAndKeepDormantEntitiesOut() throws IOException
- ownedPartiallyManagedModuleAdmitsOnlyAllowListedEntities · method · L63-L71 — @Test void ownedPartiallyManagedModuleAdmitsOnlyAllowListedEntities()
- repositoryRegistrationUsesCanonicalRootConvention · method · L73-L81 — @Test void repositoryRegistrationUsesCanonicalRootConvention() throws IOException
- count · method · L89-L96 — private int count(String javaPackage, Predicate<String> include) throws IOException
- packagesContaining · method · L102-L110 — private java.util.Set<String> packagesContaining(Predicate<String> include) throws IOException
- catalogPackage · method · L112-L117 — private static String catalogPackage(String javaPackage)
- read · method · L119-L125 — private static String read(Path path)
