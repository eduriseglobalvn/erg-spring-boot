# src/main/java/com/erg/ergspringboot/platform/concurrency/ErgReadExecutorProperties.java

- ErgReadExecutorProperties · class · L19-L87 — @Component @Validated @ConfigurationProperties("erg.performance.read-executor") public class ErgReadExecutorProperties
- getCoreSize · method · L36-L38 — public int getCoreSize()
- setCoreSize · method · L40-L42 — public void setCoreSize(int coreSize)
- getMaxSize · method · L44-L46 — public int getMaxSize()
- setMaxSize · method · L48-L50 — public void setMaxSize(int maxSize)
- getQueueCapacity · method · L52-L54 — public int getQueueCapacity()
- setQueueCapacity · method · L56-L58 — public void setQueueCapacity(int queueCapacity)
- getShutdownTimeout · method · L60-L62 — public Duration getShutdownTimeout()
- setShutdownTimeout · method · L64-L66 — public void setShutdownTimeout(Duration shutdownTimeout)
- isPoolBoundsValid · method · L68-L71 — @AssertTrue(message = "erg.performance.read-executor.max-size must be >= core-size") public boolean isPoolBoundsValid()
- isShutdownTimeoutValid · method · L73-L76 — @AssertTrue(message = "erg.performance.read-executor.shutdown-timeout must be positive") public boolean isShutdownTimeoutValid()
- validate · method · L79-L86 — public void validate()
