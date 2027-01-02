package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Trial matches: a teacher plays a game alone, as a student would, to get to know it. The room is a real one under the
 * real rules, with sample questions and, in the games played at a table, {@link PracticeBot}s in the other chairs.
 *
 * <p>Such a room has no class and no code, no student can enter it, and nothing of it is written to Postgres or Redis.
 */
@Component
public class GamePractice {

    /** What {@link Room#hostUserId} holds: no user has this id, so the teacher is a player of the room. */
    private static final String NO_HOST = "practice";
    private static final String PLAYER_NAME = "Thầy cô";
    private static final List<String> BOT_NAMES = List.of("An (máy)", "Bình (máy)", "Chi (máy)");
    /** Machine players by game; in a game that is not listed everybody plays on a field of their own. */
    private static final Map<String, Integer> BOTS = Map.of("TOWN", 3, PopEngine.TYPE, 3, SeaEngine.TYPE, 1, GameModel.GAME_TYPE_HACK, 3);
    private static final int MINUTES = 10;
    private static final int MAX_ROOMS = 100;
    /** A page that is reloaded or a line that drops comes back sooner than this. */
    static final long ABANDONED_MS = 60_000;
    private static final long TICK_MS = 100;
    private static final Logger LOG = LoggerFactory.getLogger(GamePractice.class);
    private static final RealtimeSink NOWHERE = new RealtimeSink() {
        @Override
        public void send(String frameJson) { }

        @Override
        public void close() { }
    };

    private static final class Match {
        final Room room;
        final String teacherId;
        final List<PracticeBot> bots = new ArrayList<>();
        long seenAt;

        Match(Room room, String teacherId) {
            this.room = room;
            this.teacherId = teacherId;
            this.seenAt = room.createdAt;
        }
    }

    private record Sample(String kind, String title, Map<String, Object> body, Map<String, Object> key, String solution) { }

    /** One source per machine player; a test sets a seeded one. */
    Supplier<RandomGenerator> random = Random::new;
    private final GameRoomManager manager;
    private final ObjectMapper mapper;
    private final Map<String, Match> matches = new ConcurrentHashMap<>();
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "game-practice");
        thread.setDaemon(true);
        return thread;
    });

    public GamePractice(GameRoomManager manager, ObjectMapper mapper) {
        this.manager = manager;
        this.mapper = mapper;
    }

    @PostConstruct
    void start() {
        ticker.scheduleWithFixedDelay(this::tick, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        ticker.shutdownNow();
    }

    /** A new trial match, waiting in its lobby. The one the teacher had before is over. */
    public synchronized Room open(UserAccessContext access, String gameType) {
        GameDefinition game = GameDefinition.of(gameType);
        if (game == null) throw new BadRequestException("Unknown gameType");
        for (Match match : matches.values()) {
            if (match.teacherId.equals(access.userId()) && match.room.tenantId.equals(access.tenantId())) close(match);
        }
        if (matches.size() >= MAX_ROOMS) throw new ConflictException("Too many trial matches");
        Room room = new Room();
        room.practice = true;
        room.id = UUID.randomUUID().toString();
        room.tenantId = access.tenantId();
        room.gameType = game.type();
        if (game.options() != null) game.options().forEach((name, allowed) -> room.options.put(name, allowed.get(0)));
        room.quizId = "";
        room.quizVersionId = "";
        room.quizTitle = "Câu hỏi mẫu";
        room.classId = "";
        room.className = "Chơi thử";
        room.hostUserId = NO_HOST;
        room.durationMinutes = MINUTES;
        room.rules = new Rules(true, false, true, true, true, "RANDOM");
        room.createdAt = manager.clock.getAsLong();
        room.questions = samples(game);
        room.roster.put(access.userId(), PLAYER_NAME);
        Match match = new Match(room, access.userId());
        List<String> names = BOT_NAMES.subList(0, BOTS.getOrDefault(game.type(), 0));
        for (int i = 0; i < names.size(); i++) room.roster.put("bot-" + i, names.get(i));
        manager.register(room);
        matches.put(room.id, match);
        return room;
    }

    /** Lets every machine player do what is due, and closes the matches nobody plays any more. */
    void tick() {
        for (Match match : matches.values()) {
            try {
                long now = manager.clock.getAsLong();
                if (match.room.connections.containsKey(match.teacherId)) {
                    match.seenAt = now;
                    if (match.bots.isEmpty()) seatBots(match);
                }
                if (now - match.seenAt > ABANDONED_MS || manager.get(match.room.id) == null) close(match);
                else match.bots.forEach(bot -> play(match.room, bot));
            } catch (RuntimeException failure) {
                LOG.warn("Trial match {} failed: {}", match.room.id, failure.toString());
            }
        }
    }

    /** After the teacher: who comes first has the first turn at a table, and the teacher should not wait for three others. */
    private void seatBots(Match match) {
        int count = BOTS.getOrDefault(match.room.gameType, 0);
        for (int i = 0; i < count; i++) {
            Conn conn = manager.connect(NOWHERE, match.room, "bot-" + i);
            match.bots.add(new PracticeBot(conn, i, random.get()));
        }
    }

    /** The bot looks at the room under its lock and then speaks like any other player, through the same door. */
    private void play(Room room, PracticeBot bot) {
        PracticeBot.Say[] said = new PracticeBot.Say[1];
        manager.locked(room, now -> said[0] = bot.next(room, now));
        if (said[0] != null) manager.onMessage(room, bot.conn(), said[0].type(), mapper.valueToTree(said[0].data()));
    }

    private void close(Match match) {
        matches.remove(match.room.id);
        manager.locked(match.room, now -> manager.evict(match.room));
    }

    private List<Question> samples(GameDefinition game) {
        List<Question> list = new ArrayList<>();
        try (InputStream in = GamePractice.class.getResourceAsStream("/games/practice-questions.json")) {
            for (Sample sample : mapper.readValue(in, Sample[].class)) {
                if (!game.plays(sample.kind())) continue;
                Question q = new Question();
                q.id = "practice-" + list.size();
                q.kind = sample.kind();
                q.title = sample.title();
                q.points = BigDecimal.ONE;
                q.answerKey = sample.key();
                q.solutionCorrect = "";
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
}
