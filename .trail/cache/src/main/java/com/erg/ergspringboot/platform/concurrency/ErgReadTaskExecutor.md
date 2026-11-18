# src/main/java/com/erg/ergspringboot/platform/concurrency/ErgReadTaskExecutor.java

- ErgReadTaskExecutor · class · L19-L91 — @Component public class ErgReadTaskExecutor implements AutoCloseable
- ErgReadTaskExecutor · method · L25-L30 — @Autowired public ErgReadTaskExecutor(ErgReadExecutorProperties properties)
- ErgReadTaskExecutor · method · L33-L56 — public ErgReadTaskExecutor( int coreSize, int maxSize, int queueCapacity, Duration shutdownTimeout)
- submit · method · L58-L77 — public <T> CompletableFuture<T> submit(Callable<T> task)
- close · method · L79-L90 — @Override public void close()
