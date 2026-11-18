# src/main/java/com/erg/ergspringboot/config/persistence/RuntimeDatabaseRoleGuard.java

- RuntimeDatabaseRoleGuard · class · L29-L107 — @Component @DependsOn("postgresFlyway") public class RuntimeDatabaseRoleGuard
- RuntimeDatabaseRoleGuard · method · L55-L62 — public RuntimeDatabaseRoleGuard( @Qualifier("postgresDataSource") DataSource dataSource, Environment environment, @Value("${erg.persistence.runtime-role-guard.enabled:true}") boolean enabled)
- verifyRuntimeRole · method · L64-L82 — @PostConstruct void verifyRuntimeRole() throws SQLException
- violations · method · L85-L106 — static List<String> violations(Connection connection) throws SQLException
