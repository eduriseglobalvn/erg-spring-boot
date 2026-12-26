package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The maze game over the socket: tables of a class, what each table is told, and questions that turn into power. */
class PopRoomTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), mapper,
            mock(GameSnapshotStore.class), mock(GameResultWriter.class));
    private final Map<String, Wire> wires = new LinkedHashMap<>();
    private long now = 5_000_000L;
    private Room room;

    private final class Wire implements RealtimeSink {
        final List<JsonNode> received = new ArrayList<>();
        Conn conn;

        @Override
        public void send(String frameJson) {
            received.add(mapper.readTree(frameJson));
        }

        @Override
        public void close() { }

        JsonNode last(String type) {
            return received.reversed().stream().filter(n -> n.path("type").asString("").equals(type)).findFirst()
                    .map(n -> n.path("data")).orElse(null);
        }
    }

    @BeforeEach
    void open() {
        manager.clock = () -> now;
        room = new Room();
        room.id = "pop-1";
        room.tenantId = "t";
        room.gameType = PopEngine.TYPE;
        room.hostUserId = "teacher";
        room.durationMinutes = 10;
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        for (int i = 0; i < 40; i++) room.roster.put("s" + i, "Student " + i);
        for (int i = 0; i < 5; i++) {
            Question q = new Question();
            q.id = "q" + i;
            q.kind = "single_choice";
            q.points = BigDecimal.ONE;
            q.answerKey = Map.of("correctChoiceId", "a");
            q.payload = Map.of("id", q.id);
            room.questions.add(q);
        }
        manager.register(room);
        connect("teacher");
    }

    private void connect(String... users) {
        for (String user : users) {
            Wire wire = new Wire();
            wires.put(user, wire);
            wire.conn = manager.connect(wire, room, user);
        }
    }

    private void send(String user, String type, Object data) {
        manager.onMessage(room, wires.get(user).conn, type, mapper.valueToTree(data));
    }

    /** Both clocks of the room: the shared one and the maze's. */
    private void pass(long ms) {
        now += ms;
        manager.locked(room, at -> {
            manager.tick(room, at);
            manager.popStep(room, at);
        });
    }

    private void start() {
        send("teacher", "host.start", Map.of());
        pass(3_100);
        assertThat(room.status).isEqualTo(Status.RUNNING);
    }

    private Player mateOf(Player player) {
        return room.players.values().stream().filter(p -> p != player && p.team == player.team).findFirst().orElseThrow();
    }

    @Test
    void aRoomOpensInTablesOfFourAndAnOddClassGetsABiggerOrSmallerTable() {
        assertThat(room.mode).isEqualTo("TEAM");
        assertThat(room.groupSize).isEqualTo(4);
        connect("s0", "s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8");
        Map<Integer, Long> sizes = room.players.values().stream().collect(Collectors.groupingBy(p -> p.team, Collectors.counting()));
        assertThat(sizes.values()).containsExactlyInAnyOrder(5L, 4L);
        assertThat(wires.get("s0").last("teams")).isNull();
        pass(250);
        assertThat(wires.get("s0").last("teams").path("teams")).hasSize(2);
    }

    @Test
    void aTableHearsItsOwnMazeAndNoOtherTableNorTheTeacherDoes() {
        connect("s0", "s1", "s2", "s3", "s4", "s5", "s6", "s7");
        start();
        JsonNode maze = wires.get("s0").last("pop");
        assertThat(maze.path("cells").asString("")).hasSize(PopEngine.W * PopEngine.H);
        assertThat(maze.path("pawns")).hasSize(4);
        assertThat(wires.get("teacher").last("pop")).isNull();

        pass(PopEngine.STATION_MS);
        Player s0 = room.players.get("s0");
        Player mate = mateOf(s0);
        Player stranger = room.players.values().stream().filter(p -> p.team != s0.team).findFirst().orElseThrow();
        // The teacher follows every player in the shared list, not the mazes.
        assertThat(wires.get("teacher").last("players").path("players")).hasSize(8);
        wires.values().forEach(wire -> wire.received.clear());
        send("s0", "pop.drop", Map.of());
        JsonNode dropped = wires.get(mate.userId).last("pop.ev").path("events").get(0);
        assertThat(dropped.path("k").asString("")).isEqualTo("b");
        assertThat(wires.get("s0").last("pop.ev")).isNotNull();
        assertThat(wires.get(stranger.userId).last("pop.ev")).isNull();
        assertThat(wires.get("teacher").last("pop.ev")).isNull();

        // A step through a wall or across the board is refused and the client is put back.
        send("s0", "pop.move", Map.of("x", 7, "y", 7));
        assertThat(wires.get("s0").last("pop.fix")).isNotNull();

        pass(PopEngine.FUSE_MS);
        assertThat(wires.get(mate.userId).received.stream().flatMap(n -> n.path("data").path("events").valueStream())
                .anyMatch(e -> e.path("k").asString("").equals("x"))).isTrue();
        // Their own kernel under their feet: out for a while.
        assertThat(wires.get("s0").received.stream().flatMap(n -> n.path("data").path("events").valueStream())
                .anyMatch(e -> e.path("k").asString("").equals("p") && e.path("down").asLong() > 0)).isTrue();
    }

    @Test
    void aRightAnswerAtTheStationIsALevelAndTheScoreIsWhatRanks() {
        connect("s0", "s1");
        start();
        send("s0", "round.request", Map.of("kind", "STATION"));
        Player s0 = room.players.get("s0");
        now += 400;
        send("s0", "answer", Map.of("questionId", room.questions.get(s0.current).id, "answer", Map.of("choiceId", "a")));
        pass(100);
        JsonNode me = wires.get("s0").last("pop.ev").path("events").valueStream()
                .filter(e -> e.path("k").asString("").equals("p") && e.path("id").asString("").equals("s0")).findFirst().orElseThrow();
        assertThat(me.path("reach").asInt()).isEqualTo(2);
        assertThat(s0.score).isEqualTo(PopEngine.SCORE_RIGHT);
        send("teacher", "host.end", Map.of());
        assertThat(room.finalRows.get(0)).containsEntry("playerId", "s0").containsEntry("score", PopEngine.SCORE_RIGHT);
    }

    /** Plays the last round of a ten minute match without being caught and stops {@code beforeEnd} ms early. */
    private Player playLastRound(long beforeEnd) {
        connect("s0", "s1");
        start();
        pass(5L * PopEngine.ROUND_MS + PopEngine.STATION_MS);
        Player s0 = room.players.get("s0");
        room.pop.get(s0.team).pawns.get("s0").played = true;
        now = room.endsAt - beforeEnd;
        return s0;
    }

    @Test
    void aLastRoundPlayedToItsEndPaysWhoWasNeverCaughtWhicheverClockComesFirst() {
        Player s0 = playLastRound(0);
        manager.locked(room, at -> manager.tick(room, at));
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(s0.score).isEqualTo(PopEngine.SCORE_UNCAUGHT);
        assertThat(room.finalRows.get(0)).containsEntry("playerId", "s0").containsEntry("score", PopEngine.SCORE_UNCAUGHT);
    }

    @Test
    void aLastRoundIsPaidOnceWhenTheMazeClockComesFirst() {
        Player s0 = playLastRound(0);
        manager.locked(room, at -> manager.popStep(room, at));
        manager.locked(room, at -> manager.tick(room, at));
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(s0.score).isEqualTo(PopEngine.SCORE_UNCAUGHT);
    }

    @Test
    void aRoundCutShortPaysNothingAlsoWhenEndedLongAfterAPause() {
        Player s0 = playLastRound(5_000);
        send("teacher", "host.pause", Map.of());
        now += 60_000;
        send("teacher", "host.end", Map.of());
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(s0.score).isZero();
    }

    @Test
    void aClientCannotReportItselfAScore() {
        connect("s0", "s1");
        start();
        send("s0", "progress", Map.of("value", 9999, "stage", 1, "lives", 1, "activity", ""));
        assertThat(room.players.get("s0").score).isZero();
    }

    @Test
    void aReconnectAsksForTheMazeAgain() {
        connect("s0", "s1");
        start();
        wires.get("s0").received.clear();
        send("s0", "pop.sync", Map.of());
        assertThat(wires.get("s0").last("pop").path("round").asInt(-1)).isZero();
    }
}
