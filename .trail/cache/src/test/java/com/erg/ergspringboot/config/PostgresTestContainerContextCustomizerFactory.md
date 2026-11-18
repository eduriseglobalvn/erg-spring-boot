# src/test/java/com/erg/ergspringboot/config/PostgresTestContainerContextCustomizerFactory.java

- PostgresTestContainerContextCustomizerFactory · class · L24-L96 — public class PostgresTestContainerContextCustomizerFactory implements ContextCustomizerFactory
- createContextCustomizer · method · L26-L32 — @Override public ContextCustomizer createContextCustomizer( Class<?> testClass, List<ContextConfigurationAttributes> configAttributes )
- PostgresTestContainerContextCustomizer · class · L34-L95 — static final class PostgresTestContainerContextCustomizer implements ContextCustomizer
- customizeContext · method · L36-L67 — @Override public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration mergedConfig)
- databaseAvailable · method · L69-L84 — private boolean databaseAvailable()
- equals · method · L86-L89 — @Override public boolean equals(Object other)
- hashCode · method · L91-L94 — @Override public int hashCode()
