# src/main/java/com/erg/ergspringboot/config/persistence/PostgresJpaConfig.java

- PostgresJpaConfig · class · L23-L106 — @Configuration @EnableTransactionManagement @EnableConfigurationProperties(PostgresHikariProperties.class) @EnableJpaRepositories( basePackages = JpaRegistrationCatalog.REPOSITORY_SCAN_ROOT, entityManagerFactoryRef = "postgresEntityManagerFactory", transactionManagerRef = "postgresTransactionManager" ) public class PostgresJpaConfig
- postgresDataSourceProperties · method · L33-L38 — @Bean @Primary @ConfigurationProperties("spring.datasource") public DataSourceProperties postgresDataSourceProperties()
- postgresDataSource · method · L40-L60 — @Bean @Primary public HikariDataSource postgresDataSource( @Qualifier("postgresDataSourceProperties") DataSourceProperties properties, PostgresHikariProperties poolProperties )
- hikariConfig · method · L62-L74 — static HikariConfig hikariConfig(PostgresHikariProperties properties)
- postgresManagedTypes · method · L76-L81 — @Bean @Primary public PersistenceManagedTypes postgresManagedTypes(ResourceLoader resourceLoader)
- postgresEntityManagerFactory · method · L83-L97 — @Bean @Primary @DependsOn("postgresFlyway") public LocalContainerEntityManagerFactoryBean postgresEntityManagerFactory( @Qualifier("postgresDataSource") DataSource dataSource, JpaProperties jpaProperties, @Qualifier("postgresManagedTypes") PersistenceManagedTypes managedTypes )
- postgresTransactionManager · method · L99-L105 — @Bean @Primary public PlatformTransactionManager postgresTransactionManager( @Qualifier("postgresEntityManagerFactory") LocalContainerEntityManagerFactoryBean factory )
