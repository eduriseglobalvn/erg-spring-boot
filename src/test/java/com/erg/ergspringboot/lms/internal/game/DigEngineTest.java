package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.game.DigEngine.Beach;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The DIG game over the room's socket logic: what a move does, what a player is told, and what stays on the server. */
class DigEngineTest {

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
        room.id = "dig-1";
        room.tenantId = "t";
        room.gameType = "DIG";
        room.hostUserId = "teacher";
        room.durationMinutes = 10;
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        for (int i = 0; i < 4; i++) room.roster.put("s" + i, "Student " + i);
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
        connect("s0");
        connect("s1");
        send("teacher", "host.start", Map.of());
        now += 3_100;
        manager.locked(room, at -> manager.tick(room, at));
        assertThat(room.status).isEqualTo(Status.RUNNING);
    }

    private void connect(String user) {
        Wire wire = new Wire();
        wires.put(user, wire);
        wire.conn = manager.connect(wire, room, user);
    }

    private void send(String user, String type, Object data) {
        manager.onMessage(room, wires.get(user).conn, type, mapper.valueToTree(data));
    }

    private void move(String user, int from, int to) {
        send(user, "dig.move", Map.of("from", from, "to", to));
    }

    private void answer(String user, boolean right) {
        now += 400;
        send(user, "round.request", Map.of("kind", "SPADE"));
        Player p = room.players.get(user);
        send(user, "answer", Map.of("questionId", room.questions.get(p.current).id, "answer", Map.of("choiceId", right ? "a" : "b")));
        send(user, "next", Map.of());
    }

    private Beach beach(String user) {
        return room.dig.get(user);
    }

    private JsonNode view(String user) {
        return wires.get(user).last("dig");
    }

    @RepeatedTest(30)
    void everyPlayerGetsAnUnfinishedBeachWithCrabsOnSandAndTheHostNone() {
        Beach b = beach("s0");
        JsonNode v = view("s0");
        assertThat(v.path("side").asInt()).isEqualTo(5);
        assertThat(v.path("moves").asInt()).as("the first question comes before the first crab").isZero();
        assertThat(v.path("done").asBoolean()).isFalse();
        assertThat(v.path("cells")).hasSize(25).filteredOn(c -> c.asInt() == DigEngine.CRAB).hasSize(3);
        assertThat(b.numbers).isGreaterThanOrEqualTo(3);
        assertThat(b.matched * 2).as("a beach starts well off").isLessThanOrEqualTo(b.numbers);
        for (int i = 0; i < 25; i++) {
            if (b.crab[i] || b.home[i]) assertThat(b.want[i]).as("no crab ever belongs on a number").isEqualTo(DigEngine.SAND);
        }
        assertThat(wires.get("teacher").last("dig")).isNull();
    }

    @Test
    void theLayoutTheBeachWasMadeFromNeverLeavesTheServer() {
        answer("s0", true);
        move("s0", crabAt(beach("s0")), sand(beach("s0")));
        for (JsonNode message : wires.get("s0").received) assertThat(message.toString()).doesNotContain("home");
        assertThat(view("s0").properties().stream().map(Map.Entry::getKey))
                .containsExactly("level", "side", "cells", "moves", "matched", "numbers", "done", "score");
    }

    @Test
    void aMoveCostsOneAndNothingMovesWithoutMovesUntilARightAnswer() {
        Beach b = beach("s0");
        answer("s0", true);
        int from = crabAt(b);
        int to = sand(b);
        move("s0", from, to);
        assertThat(b.crab[from]).isFalse();
        assertThat(b.crab[to]).isTrue();
        assertThat(b.moves).isEqualTo(DigEngine.MOVES - 1);
        assertThat(view("s0").path("cells").get(to).asInt()).isEqualTo(DigEngine.CRAB);
        b.moves = 0;
        move("s0", to, from);
        assertThat(b.crab[to]).as("no move left").isTrue();
        assertThat(wires.get("s0").last("error").path("code").asString()).isEqualTo("NO_MOVES");
        answer("s0", false);
        assertThat(b.moves).isZero();
        answer("s0", true);
        assertThat(view("s0").path("moves").asInt()).isEqualTo(DigEngine.MOVES);
        move("s0", to, from);
        assertThat(b.crab[from]).isTrue();
    }

    @Test
    void aCrabOnlyGoesToAFreeSquareOfSand() {
        Beach b = beach("s0");
        int crab = crabAt(b);
        int number = 0;
        while (b.want[number] == DigEngine.SAND) number++;
        int other = 24;
        while (!b.crab[other]) other--;
        for (int[] bad : new int[][] {{crab, number}, {crab, other}, {sand(b), crab}, {crab, 25}, {-1, sand(b)}}) {
            wires.get("s0").received.clear();
            move("s0", bad[0], bad[1]);
            assertThat(wires.get("s0").last("error").path("code").asString()).isEqualTo("BAD_MOVE");
        }
        assertThat(b.moves).isEqualTo(DigEngine.START_MOVES);
    }

    @Test
    void aFinishedBeachPaysABonusStopsMovingAndTheNextOneIsHarder() {
        Beach b = beach("s0");
        Player p = room.players.get("s0");
        b.moves = 100;
        solve("s0", b);
        assertThat(b.done()).isTrue();
        assertThat(view("s0").path("done").asBoolean()).isTrue();
        assertThat(p.score).isEqualTo(b.numbers * DigEngine.MATCH_POINTS + DigEngine.CLEAR_POINTS);
        int moves = b.moves;
        move("s0", crabAt(b), sand(b));
        assertThat(b.moves).as("a finished beach stands still").isEqualTo(moves);
        send("s0", "dig.next", Map.of());
        Beach next = beach("s0");
        assertThat(next.level).isEqualTo(2);
        assertThat(next.side).isEqualTo(6);
        assertThat(next.moves).isEqualTo(moves);
        assertThat(p.score).isEqualTo(next.banked + next.matched * DigEngine.MATCH_POINTS);
        assertThat(next.banked).isEqualTo(b.numbers * DigEngine.MATCH_POINTS + DigEngine.CLEAR_POINTS);
        assertThat(DigEngine.crabs(4)).isEqualTo(8);
        assertThat(DigEngine.crabs(5)).isEqualTo(9);
        assertThat(DigEngine.crabs(40)).isEqualTo(DigEngine.MOST_CRABS);
    }

    @Test
    void theBeachIsStillThereAfterALostConnectionAndStandsStillWhilePaused() {
        answer("s0", true);
        move("s0", crabAt(beach("s0")), sand(beach("s0")));
        String cells = view("s0").path("cells").toString();
        manager.disconnect(room, wires.get("s0").conn);
        connect("s0");
        assertThat(view("s0").path("cells").toString()).isEqualTo(cells);
        send("teacher", "host.pause", Map.of());
        move("s0", crabAt(beach("s0")), sand(beach("s0")));
        assertThat(beach("s0").moves).isEqualTo(DigEngine.MOVES - 1);
    }

    @Test
    void aClientReportingProgressGainsNothing() {
        int before = room.players.get("s0").score;
        send("s0", "progress", Map.of("value", 9_999, "stage", 1, "lives", 0, "activity", ""));
        assertThat(room.players.get("s0").score).isEqualTo(before);
    }

    /** Walks every crab that is not at home to a free home square. */
    private void solve(String user, Beach b) {
        for (int from = 0; from < b.crab.length; from++) {
            if (!b.crab[from] || b.home[from]) continue;
            int to = 0;
            while (!b.home[to] || b.crab[to]) to++;
            move(user, from, to);
        }
    }

    private static int crabAt(Beach b) {
        int i = 0;
        while (!b.crab[i]) i++;
        return i;
    }

    private static int sand(Beach b) {
        int i = 0;
        while (b.crab[i] || b.want[i] != DigEngine.SAND) i++;
        return i;
    }
}
