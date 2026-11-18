# src/main/java/com/erg/ergspringboot/config/persistence/TenantAwareJpaTransactionManager.java

- TenantAwareJpaTransactionManager · class · L29-L68 — public class TenantAwareJpaTransactionManager extends JpaTransactionManager
- TenantAwareJpaTransactionManager · method · L33-L35 — public TenantAwareJpaTransactionManager(EntityManagerFactory entityManagerFactory)
- doBegin · method · L37-L41 — @Override protected void doBegin(Object transaction, TransactionDefinition definition)
- applyTenantGuc · method · L43-L67 — private void applyTenantGuc()
