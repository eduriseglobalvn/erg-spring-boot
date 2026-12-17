package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** A class of 50 bots plays a whole firewall match: no message may fail and nobody may see a teammate as a target. */
class GameRoomCrowdTest {

    private static final int PLAYERS = 50;
    private final ObjectMapper mapper = new ObjectMapper();
    private final GameRoomManager manager = new GameRoomManager(
            new GradingEngine(), new GameBalance(), mapper, mock(GameSnapshotStore.class), mock(GameResultWriter.class));
    private long now = 9_000_000L;

    private static final class Bot implements RealtimeSink {
        final ObjectMapper mapper;
        final List<JsonNode> received = new ArrayList<>();
        GameModel.Conn conn;

        Bot(ObjectMapper mapper) {
            this.mapper = mapper;
        }

        @Override
        public void send(String frameJson) {
            received.add(mapper.readTree(frameJson));
        }

        @Override
        public void close() { }

        JsonNode last(String type) {
            for (int i = received.size() - 1; i >= 0; i--) {
                if (received.get(i).path("type").asString("").equals(type)) return received.get(i).path("data");
            }
            return null;
        }
    }

    private void send(Room room, Bot bot, String type, String data) {
        manager.onMessage(room, bot.conn, type, mapper.readTree(data));
    }

    @ParameterizedTest
    @CsvSource({"SOLO,0", "PAIR,2", "TEAM,5"})
    void fiftyPlayersFinishAMatch(String mode, int groupSize) throws Exception {
        manager.clock = () -> now;
        Room room = new Room();
        room.id = "crowd";
        room.tenantId = "t";
        room.hostUserId = "teacher";
        room.durationMinutes = 5;
        room.rules = new Rules(true, false, true, true, true, "LESSON");
        for (int i = 0; i < PLAYERS; i++) room.roster.put("s" + i, "HS" + i);
        for (int i = 0; i < 12; i++) {
            Question q = new Question();
            q.id = "q" + i;
            q.kind = "single_choice";
            q.points = BigDecimal.ONE;
            q.title = "Q" + i;
            q.answerKey = Map.of("correctChoiceId", "a");
            q.payload = Map.of("id", q.id, "choices", List.of(Map.of("id", "a"), Map.of("id", "b")));
            room.questions.add(q);
        }
        manager.register(room);
        Bot host = new Bot(mapper);
        host.conn = manager.connect(host, room, "teacher");
        List<Bot> bots = new ArrayList<>();
        for (int i = 0; i < PLAYERS; i++) {
            Bot bot = new Bot(mapper);
            bot.conn = manager.connect(bot, room, "s" + i);
            bots.add(bot);
        }
        send(room, host, "host.settings", "{\"mode\":\"" + mode + "\",\"groupSize\":" + groupSize + ",\"minutes\":5}");
        send(room, host, "host.start", "{}");
        now += 3_100;
        manager.locked(room, at -> manager.tick(room, at));
        assertThat(room.status).isEqualTo(Status.RUNNING);

        Random random = new Random(7);
        Set<String> kinds = new HashSet<>();
        long started = System.nanoTime();
        while (room.status == Status.RUNNING) {
            for (Bot bot : bots) {
                JsonNode machine = bot.last("room.state").path("machine");
                assertThat(machine.path("targets").size()).isLessThanOrEqualTo(5);
                int myTeam = room.players.get(bot.conn.userId()).team;
                for (JsonNode t : machine.path("targets")) {
                    if (myTeam > 0) assertThat(t.path("team").asInt()).isNotEqualTo(myTeam);
                    assertThat(t.path("playerId").asString("")).isNotEqualTo(bot.conn.userId());
                }
                String act = choose(machine, random);
                int before = bot.received.size();
                send(room, bot, "act", act);
                JsonNode reply = bot.received.get(bot.received.size() - 1);
                assertThat(bot.received.size()).isGreaterThan(before);
                if (reply.path("type").asString("").equals("error")) {
                    assertThat(reply.path("data").path("code").asString("")).isNotEqualTo("BAD_MESSAGE");
                    continue;
                }
                kinds.add(mapper.readTree(act).path("kind").asString(""));
                String id = bot.last("question").path("question").path("id").asString("");
                String choice = random.nextInt(10) < 7 ? "a" : "b";
                send(room, bot, "answer", "{\"questionId\":\"" + id + "\",\"answer\":{\"choiceId\":\"" + choice + "\"}}");
                assertThat(bot.last("error") == null || !bot.last("error").path("code").asString("").equals("BAD_MESSAGE")).isTrue();
                send(room, bot, "next", "{}");
            }
            now += 1_100;
            manager.locked(room, at -> manager.tick(room, at));
        }
        long ms = (System.nanoTime() - started) / 1_000_000;

        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(kinds).contains("DECODE", "HACK", "PATCH", "STORE", "SERVER");
        assertThat(bots.get(0).last("room.ended").path("final").size()).isGreaterThan(0);
        for (Bot bot : bots) {
            for (JsonNode frame : bot.received) {
                assertThat(frame.path("data").path("code").asString("")).isNotEqualTo("BAD_MESSAGE");
            }
        }
        // 50 players x ~270 turns of act, answer, next in one room, single-threaded: well under a second per turn.
        assertThat(ms).isLessThan(30_000);
        System.out.println(mode + " crowd: " + ms + " ms, frames to host " + host.received.size());
    }

    /** What a student would press: a ready hole first, the server near the end, else decode, hack or store. */
    private static String choose(JsonNode machine, Random random) {
        for (JsonNode h : machine.path("holes")) {
            if (h.path("ready").asBoolean()) return "{\"kind\":\"PATCH\",\"item\":" + h.path("index").asInt() + "}";
        }
        int roll = random.nextInt(10);
        if (roll == 0) return "{\"kind\":\"SERVER\"}";
        if (roll <= 3 && machine.path("targets").size() > 0) {
            JsonNode t = machine.path("targets").get(random.nextInt(machine.path("targets").size()));
            JsonNode doors = t.path("doors");
            for (int d = 0; d < doors.size(); d++) {
                String door = doors.get(d).asString("");
                if (door.equals("LOCKED") || door.equals("STRONG")) {
                    return "{\"kind\":\"HACK\",\"target\":\"" + t.path("playerId").asString("") + "\",\"door\":" + d + "}";
                }
            }
            return "{\"kind\":\"HACK\",\"target\":\"" + t.path("playerId").asString("") + "\",\"item\":0}";
        }
        if (roll == 4 && machine.path("canStore").asBoolean()) return "{\"kind\":\"STORE\"}";
        return "{\"kind\":\"DECODE\"}";
    }
}
