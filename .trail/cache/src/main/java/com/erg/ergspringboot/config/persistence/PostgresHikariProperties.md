# src/main/java/com/erg/ergspringboot/config/persistence/PostgresHikariProperties.java

- PostgresHikariProperties · struct · L5-L17 — @ConfigurationProperties("spring.datasource.hikari") public record PostgresHikariProperties( String poolName, int maximumPoolSize, int minimumIdle, long connectionTimeout, long validationTimeout, long initializationFailTimeout, long idleTimeout, long maxLifetime, boolean autoCommit )
