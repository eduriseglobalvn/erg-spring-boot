# src/main/java/com/erg/ergspringboot/platform/events/ClusterJobLock.java

- ClusterJobLock · class · L19-L73 — @Component public class ClusterJobLock
- ClusterJobLock · method · L28-L30 — public ClusterJobLock(DataSource dataSource)
- runExclusively · method · L33-L38 — public boolean runExclusively(String jobName, Runnable task)
- callExclusively · method · L41-L59 — public <T> T callExclusively(String jobName, Supplier<T> task)
- lockKey · method · L61-L63 — public static long lockKey(String jobName)
- advisory · method · L65-L72 — private static boolean advisory(Connection connection, String sql, long key) throws SQLException
