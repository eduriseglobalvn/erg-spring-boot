# src/main/java/com/erg/ergspringboot/config/persistence/FlywayConfig.java

- FlywayConfig · class · L19-L127 — @Configuration @ImportRuntimeHints(FlywayRuntimeHints.class) public class FlywayConfig
- postgresFlyway · method · L33-L48 — @Bean(initMethod = "migrate") @ConditionalOnProperty(prefix = "spring.flyway", name = "enabled", havingValue = "true") public Flyway postgresFlyway( @Qualifier("postgresDataSourceProperties") DataSourceProperties properties, Environment environment )
- demoPurgeInitSql · method · L59-L61 — static String demoPurgeInitSql(Environment environment)
- baselineOnMigrate · method · L79-L84 — static boolean baselineOnMigrate(Environment environment)
- isProduction · method · L86-L88 — private static boolean isProduction(Environment environment)
- migrationDataSource · method · L90-L97 — private DataSource migrationDataSource(DataSourceProperties properties, Environment environment)
- disabledPostgresFlyway · method · L104-L108 — @Bean(name = "postgresFlyway") @ConditionalOnProperty(prefix = "spring.flyway", name = "enabled", havingValue = "false", matchIfMissing = true) public Flyway disabledPostgresFlyway(@Qualifier("postgresDataSource") DataSource dataSource)
- resolveMigrationLocations · method · L110-L114 — static String[] resolveMigrationLocations(Environment environment)
- resolveMigrationLocation · method · L116-L126 — private static String resolveMigrationLocation(Environment environment)
