# src/main/java/com/erg/ergspringboot/platform/concurrency/ModuleEventTaskExecutorConfig.java

- ModuleEventTaskExecutorConfig · class · L12-L49 — @Configuration public class ModuleEventTaskExecutorConfig
- moduleEventIoExecutor · method · L15-L31 — @Bean(name = {"applicationTaskExecutor", "moduleEventIoExecutor"}) ThreadPoolTaskExecutor moduleEventIoExecutor( ErgModuleEventsProperties properties, ObjectProvider<MeterRegistry> metrics)
- moduleEventCpuExecutor · method · L33-L48 — @Bean(name = "moduleEventCpuExecutor") ThreadPoolTaskExecutor moduleEventCpuExecutor( ErgModuleEventsProperties properties)
