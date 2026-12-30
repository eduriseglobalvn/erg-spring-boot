package com.erg.ergspringboot.platform.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.platform.events.ErgModuleEventsProperties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Module listeners are {@code @Async}: with the scheduler in the context there are two TaskExecutor beans, and
 * Spring then only uses the bounded pool if it is named {@code taskExecutor}. Otherwise it silently starts one
 * thread per event.
 */
class ModuleEventExecutorAsyncTest {

    @Test
    void asyncWorkRunsOnTheBoundedModuleEventPoolAlsoWithASchedulerInTheContext() throws Exception {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(App.class)) {
            String thread = context.getBean(Worker.class).threadName().get(5, TimeUnit.SECONDS);

            assertThat(thread).startsWith("erg-module-event-io-");
        }
    }

    @Configuration
    @EnableAsync
    @Import(ModuleEventTaskExecutorConfig.class)
    static class App {
        @Bean
        ErgModuleEventsProperties moduleEventsProperties() {
            return new ErgModuleEventsProperties();
        }

        @Bean
        ThreadPoolTaskScheduler taskScheduler() {
            return new ThreadPoolTaskScheduler();
        }

        @Bean
        Worker worker() {
            return new Worker();
        }
    }

    static class Worker {
        @Async
        public CompletableFuture<String> threadName() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }
    }
}
