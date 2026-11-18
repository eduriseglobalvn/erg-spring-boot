# src/test/java/com/erg/ergspringboot/config/persistence/FlywayConfigTest.java

- FlywayConfigTest · class · L12-L118 — class FlywayConfigTest
- postgresFlywayIsNotCreatedWhenFlywayIsDisabled · method · L14-L25 — @Test void postgresFlywayIsNotCreatedWhenFlywayIsDisabled() throws Exception
- enabledFlywayDoesNotDependOnTheHikariDataSource · method · L27-L36 — @Test void enabledFlywayDoesNotDependOnTheHikariDataSource() throws Exception
- productionUsesTheConfiguredFilesystemMigrationLocation · method · L38-L51 — @Test void productionUsesTheConfiguredFilesystemMigrationLocation() throws Exception
- onlyTheDevProfileGetsTheDemoSeedLocation · method · L53-L71 — @Test void onlyTheDevProfileGetsTheDemoSeedLocation()
- productionNeverBaselinesUnlessExplicitlyAllowed · method · L73-L84 — @Test void productionNeverBaselinesUnlessExplicitlyAllowed()
- demoPurgeIsOffUnlessExplicitlyEnabled · method · L86-L93 — @Test void demoPurgeIsOffUnlessExplicitlyEnabled()
- flywayCanUseMigrationOwnerCredentialsSeparateFromRuntimeDatasource · method · L95-L117 — @Test void flywayCanUseMigrationOwnerCredentialsSeparateFromRuntimeDatasource() throws Exception
