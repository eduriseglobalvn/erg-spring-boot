package com.erg.ergspringboot.platform.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel.Caller;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Real Tomcat + {@link RealtimeHub}, many JDK WebSocket clients on one topic: measures fan-out latency.
 * Off by default; run with {@code ./mvnw -o test -Dtest=RealtimeHubLoadTest -Drealtime.load=true [-Drealtime.clients=2000]}.
 */
@EnabledIfSystemProperty(named = "realtime.load", matches = "true")
@SpringBootTest(classes = RealtimeHubLoadTest.LoadServer.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "erg.scheduling.enabled=false")
class RealtimeHubLoadTest {

    private static final int CLIENTS = Integer.getInteger("realtime.clients", 1000);
    private static final int ROUNDS = 20;

    @LocalServerPort
    int port;

    @Autowired
    RealtimeHub hub;

    @Test
    void fansOutToManySockets() throws Exception {
        HttpClient http = HttpClient.newHttpClient();
        CountDownLatch done = new CountDownLatch(CLIENTS * ROUNDS);
        ConcurrentLinkedQueue<Long> latenciesNs = new ConcurrentLinkedQueue<>();
        List<WebSocket> sockets = new ArrayList<>();
        long openStart = System.nanoTime();
        // Batches of 100: a burst beyond server.tomcat.accept-count (100) is refused at the TCP backlog, which is
        // why the browser client spreads its reconnects with jitter.
        for (int batch = 0; batch < CLIENTS; batch += 100) {
            List<CompletableFuture<WebSocket>> opening = new ArrayList<>();
            for (int i = batch; i < Math.min(CLIENTS, batch + 100); i++) {
                opening.add(http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(20))
                        .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new Counter(done, latenciesNs)));
            }
            for (CompletableFuture<WebSocket> future : opening) sockets.add(future.get(30, TimeUnit.SECONDS));
        }
        for (WebSocket socket : sockets) socket.sendText("{\"op\":\"sub\",\"topic\":\"load:room\"}", true);
        long deadline = System.currentTimeMillis() + 30_000;
        while (hub.subscriberCount("load:room") < CLIENTS && System.currentTimeMillis() < deadline) Thread.sleep(20);
        long openMs = (System.nanoTime() - openStart) / 1_000_000;
        assertThat(hub.subscriberCount("load:room")).isEqualTo(CLIENTS);

        long publishStart = System.nanoTime();
        for (int round = 0; round < ROUNDS; round++) {
            hub.publish("load:room", "tick", Map.of("at", System.nanoTime()));
            Thread.sleep(50);
        }
        assertThat(done.await(60, TimeUnit.SECONDS)).as("every client got every frame").isTrue();
        long totalMs = (System.nanoTime() - publishStart) / 1_000_000;

        long[] sorted = latenciesNs.stream().mapToLong(Long::longValue).sorted().toArray();
        System.out.printf("[realtime-load] clients=%d open+sub=%dms frames=%d total=%dms p50=%.1fms p99=%.1fms max=%.1fms%n",
                CLIENTS, openMs, sorted.length, totalMs, pct(sorted, 50), pct(sorted, 99), sorted[sorted.length - 1] / 1e6);
        for (WebSocket socket : sockets) socket.abort();
    }

    private static double pct(long[] sorted, int p) {
        return sorted[Math.min(sorted.length - 1, sorted.length * p / 100)] / 1e6;
    }

    /** Counts tick frames and records publish-to-receive latency (same JVM, same clock). */
    private static final class Counter implements WebSocket.Listener {
        private static final ObjectMapper MAPPER = new ObjectMapper();
        private final CountDownLatch done;
        private final ConcurrentLinkedQueue<Long> latenciesNs;
        private final StringBuilder partial = new StringBuilder();

        Counter(CountDownLatch done, ConcurrentLinkedQueue<Long> latenciesNs) {
            this.done = done;
            this.latenciesNs = latenciesNs;
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                JsonNode frame = MAPPER.readTree(partial.toString());
                partial.setLength(0);
                if ("tick".equals(frame.path("type").asString(""))) {
                    latenciesNs.add(System.nanoTime() - frame.path("data").path("at").asLong());
                    done.countDown();
                }
            }
            socket.request(1);
            return null;
        }
    }

    @Configuration
    @EnableWebSocket
    @ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class})
    static class LoadServer implements WebSocketConfigurer {

        @Bean
        RealtimeHub realtimeHub() {
            RealtimeChannel load = new RealtimeChannel() {
                @Override
                public String prefix() {
                    return "load";
                }

                @Override
                public RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink) {
                    return RealtimeSubscription.NONE;
                }
            };
            return new RealtimeHub(List.of(load), new ObjectMapper(), new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
        }

        @Override
        public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
            registry.addHandler(realtimeHub(), "/ws").setAllowedOriginPatterns("*").addInterceptors(new HandshakeInterceptor() {
                @Override
                public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                        Map<String, Object> attributes) {
                    attributes.put(RealtimeHub.CALLER, new Caller(null, null));
                    return true;
                }

                @Override
                public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                        Exception exception) { }
            });
        }
    }
}
