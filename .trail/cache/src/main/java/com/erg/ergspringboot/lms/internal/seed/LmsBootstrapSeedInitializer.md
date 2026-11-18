# src/main/java/com/erg/ergspringboot/lms/internal/seed/LmsBootstrapSeedInitializer.java

- LmsBootstrapSeedInitializer · class · L9-L24 — @Component @Profile("!prod") @ConditionalOnProperty(prefix = "erg.lifecycle", name = "lms-seed-on-startup", havingValue = "true") public class LmsBootstrapSeedInitializer implements ApplicationRunner
- LmsBootstrapSeedInitializer · method · L16-L18 — public LmsBootstrapSeedInitializer(LmsBootstrapSeedService lmsBootstrapSeedService)
- run · method · L20-L23 — @Override public void run(ApplicationArguments args)
