# src/main/java/com/erg/ergspringboot/lms/internal/seed/QuestionBankDemoSeedInitializer.java

- QuestionBankDemoSeedInitializer · class · L9-L24 — @Component @Profile("!prod") @ConditionalOnProperty(prefix = "erg.lifecycle", name = "question-bank-seed-on-startup", havingValue = "true") public class QuestionBankDemoSeedInitializer implements ApplicationRunner
- QuestionBankDemoSeedInitializer · method · L16-L18 — public QuestionBankDemoSeedInitializer(QuestionBankDemoBootstrapSeedService questionBankDemoSeedService)
- run · method · L20-L23 — @Override public void run(ApplicationArguments args)
