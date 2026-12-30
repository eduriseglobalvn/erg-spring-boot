package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Trial server for game screens: the real engine, room manager and {@code /ws} hub with one room that opens again
 * when it is over, and no database, Redis or login. Never part of the application: it lives in the test sources, and
 * {@code @TestConfiguration} keeps the component scan of integration tests away from it.
 *
 * <p>Room {@code trial-<TYPE>~<name>}, e.g. {@code /student/games/trial-CLIMB~An} and {@code /teacher/games/trial-CLIMB~host}:
 * the name {@code host} is the teacher, any other name a student.
 *
 * <p>{@code /teacher/games/practice/<TYPE>} works too: the teacher's trial match against machine players
 * ({@link GamePractice}), one at a time.
 */
@TestConfiguration
@EnableWebMvc
@EnableWebSocket
@ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class})
public class GameDevServer implements WebSocketConfigurer {

    private static final String HOST = "host";
    private static final int PORT = 1606;

    private final ObjectMapper mapper = new ObjectMapper();
    private final GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), mapper,
            Mockito.mock(GameSnapshotStore.class), Mockito.mock(GameResultWriter.class));
    private final Map<String, Room> rooms = new LinkedHashMap<>();
    /** The one who plays trial matches against the machine. */
    private static final String SOLO = "solo";
    private final GamePractice practice = new GamePractice(manager, mapper);

    {
        practice.start();
    }

    public static void main(String[] args) {
        new SpringApplicationBuilder(GameDevServer.class)
                .properties("spring.config.location=optional:classpath:/none/", "server.port=" + PORT).run(args);
    }

    @Bean
    GameRoomManager manager() {
        return manager;
    }

    /** What the page asks first, to know which game to show. */
    @RestController
    static final class Rooms {
        private final GameDevServer server;
        private final GameRoomService service = Mockito.mock(GameRoomService.class, Mockito.CALLS_REAL_METHODS);

        Rooms(GameDevServer server) {
            this.server = server;
        }

        @GetMapping("/api/v1/lms/games/rooms/{key}")
        ApiResponse<GameDtos.RoomSummary> get(@PathVariable String key) {
            Room trial = server.manager.get(key);
            if (trial != null) return ApiResponse.success(200, "Room", service.summary(trial), "", "");
            // The page subscribes with the id of the summary: keep the name of the seat in it.
            GameDtos.RoomSummary s = service.summary(server.room(typeOf(key)));
            return ApiResponse.success(200, "Room", new GameDtos.RoomSummary(key, s.gameType(), s.code(), s.status(), s.classId(),
                    s.className(), s.quizId(), s.quizVersionId(), s.quizTitle(), s.questionSet(), s.durationMinutes(), s.rules(), s.mode(),
                    s.playerCount(), s.questionCount(), s.accuracy(), s.createdAt(), s.startedAt(), s.endedAt(), s.quizIds(),
                    s.quizTitles()), "", "");
        }

        @PostMapping("/api/v1/lms/games/rooms/practice")
        ApiResponse<GameDtos.RoomSummary> practice(@RequestBody GameDtos.PracticeRoomRequest body) {
            UserAccessContext solo = new UserAccessContext(SOLO, "trial", List.of(), List.of(), null, null);
            return ApiResponse.success(200, "Practice room", service.summary(server.practice.open(solo, body.gameType())), "", "");
        }
    }

    private static String typeOf(String key) {
        return key.substring(key.indexOf('-') + 1, key.indexOf('~'));
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        DefaultHandshakeHandler handshake = new DefaultHandshakeHandler() {
            @Override
            protected java.security.Principal determineUser(ServerHttpRequest request, WebSocketHandler handler, Map<String, Object> attributes) {
                attributes.put("realtimeCaller", new RealtimeChannel.Caller(ErgPrincipal.authenticated(null, null, "trial",
                        List.of(), List.of(), List.of(), List.of(), "", "", Map.of()), null));
                return null;
            }
        };
        handshake.setSupportedProtocols("erg");
        registry.addHandler(new RealtimeHub(List.of(new TrialChannel()), mapper, new io.micrometer.core.instrument.simple.SimpleMeterRegistry()), "/ws").setHandshakeHandler(handshake).setAllowedOriginPatterns("*");
    }

    private final class TrialChannel implements RealtimeChannel {
        @Override
        public String prefix() {
            return "game";
        }

        @Override
        public RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink) {
            // A trial match against the machine is found by its id; its only human player is SOLO.
            Room trial = manager.get(key);
            String name = trial != null ? SOLO : key.substring(key.indexOf('~') + 1);
            Room room = trial != null ? trial : room(typeOf(key));
            if (trial == null) room.roster.putIfAbsent(name, name);
            if (name.equals(HOST)) room.roster.remove(HOST);
            // Every name has a topic of its own, the room does not know that.
            String own = "\"topic\":" + mapper.writeValueAsString("game:" + key);
            String shared = "\"topic\":" + mapper.writeValueAsString(GameRoomManager.topic(room));
            Conn conn = manager.connect(new RealtimeSink() {
                @Override
                public void send(String frameJson) {
                    sink.send(frameJson.replace(shared, own));
                }

                @Override
                public void close() {
                    sink.close();
                }
            }, room, name);
            return new RealtimeSubscription() {
                @Override
                public void onMessage(String type, JsonNode message) {
                    manager.onMessage(room, conn, type, message);
                }

                @Override
                public void onClose() {
                    manager.disconnect(room, conn);
                }
            };
        }
    }

    private synchronized Room room(String type) {
        Room open = rooms.get(type);
        if (open != null && open.open()) return open;
        Room room = new Room();
        room.id = UUID.randomUUID().toString();
        room.tenantId = "trial";
        room.gameType = type;
        room.quizTitle = "Câu hỏi mẫu";
        room.className = "Lớp thử";
        room.hostUserId = HOST;
        room.durationMinutes = 10;
        room.rules = new Rules(true, false, true, true, true, "RANDOM");
        room.options.put("map", "snow");
        room.questions.addAll(samples());
        room.questions.removeIf(q -> !room.definition().plays(q.kind));
        rooms.put(type, room);
        return manager.register(room);
    }

    /** One question of every kind a room plays, in the shape the published packages have. */
    private List<Question> samples() {
        List<Question> list = new ArrayList<>();
        try (InputStream in = GameDevServer.class.getResourceAsStream("/games/sample-questions.json")) {
            for (Sample sample : mapper.readValue(in, Sample[].class)) {
                Question q = new Question();
                q.id = "q" + list.size();
                q.kind = sample.kind();
                q.title = sample.title();
                q.points = BigDecimal.ONE;
                q.answerKey = sample.key();
                q.solutionIncorrect = sample.solution();
                q.payload = new LinkedHashMap<>(sample.body());
                q.payload.putAll(Map.of("id", q.id, "kind", q.kind, "title", q.title, "points", 1));
                list.add(q);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return list;
    }

    private record Sample(String kind, String title, Map<String, Object> body, Map<String, Object> key, String solution) { }
}
